"""Telegram bot that sells Premium for Telegram Stars (XTR), fully automatic.

The app's "Buy" button opens https://t.me/<bot>?start=u<ID>_d<days>; the bot sends an invoice
for that plan, and after the payment it grants Premium to that account at once.

No webhook and no certificate are needed: the bot long-polls getUpdates from this server.
Set SIPAR_BOT_TOKEN in /etc/sipar/backend.env (from @BotFather) and restart; empty = bot off.
"""
import asyncio
import json
import logging
import re

import httpx

from . import config, db

log = logging.getLogger("sipar.bot")

ID_RE = re.compile(r"^#?\s*(\d{1,9})$")
START_RE = re.compile(r"^u(\d{1,9})(?:_d(\d{1,4}))?$")


stars_for = db.stars_for


def plan_name(days: int) -> str:
    if days % 365 == 0:
        n = days // 365
        return f"{n} год" if n == 1 else f"{n} года" if n < 5 else f"{n} лет"
    if days % 30 == 0:
        n = days // 30
        return f"{n} месяц" if n == 1 else f"{n} месяца" if n < 5 else f"{n} месяцев"
    return f"{days} дней"


def fmt_date(ts: int) -> str:
    import datetime as dt
    return dt.datetime.fromtimestamp(ts, dt.timezone(dt.timedelta(hours=3))).strftime("%d.%m.%Y")


class Bot:
    def __init__(self, token: str, db_path: str | None = None, transport: httpx.AsyncBaseTransport | None = None,
                 on_paid=None):
        self.token = token
        self.db_path = db_path
        self.client = httpx.AsyncClient(base_url=f"https://api.telegram.org/bot{token}/", timeout=70, transport=transport)
        self.on_paid = on_paid or (lambda: None)   # e.g. push the new Premium to the VPN servers

    async def api(self, method: str, **params):
        r = await self.client.post(method, json=params)
        data = r.json()
        if not data.get("ok"):
            raise RuntimeError(f"{method}: {data.get('description')}")
        return data["result"]

    # ---------- texts ----------
    def support_line(self, con) -> str:
        url = db.get_links(con)["support_url"]
        return f"Поддержка: {url}" if url else "Поддержка: кнопка «Поддержка» в настройках приложения."

    def plans_keyboard(self, con, user_id: int) -> dict:
        rows = [[{"text": f"{plan_name(p['days'])} — {stars_for(p)} ⭐", "callback_data": f"buy:{user_id}:{p['days']}"}]
                for p in db.get_plans(con)]
        url = db.get_links(con)["support_url"]
        if url:
            rows.append([{"text": "💳 Оплатить картой — написать в поддержку", "url": url}])
        return {"inline_keyboard": rows}

    def find_user(self, con, user_id: int):
        u = con.execute("SELECT * FROM users WHERE id = ?", (user_id,)).fetchone()
        if u is None or u["banned"] or u["device_id"].startswith("deleted-"):
            return None
        return u

    # ---------- updates ----------
    async def handle(self, con, upd: dict) -> None:
        if "pre_checkout_query" in upd:
            await self.pre_checkout(con, upd["pre_checkout_query"])
        elif "callback_query" in upd:
            await self.callback(con, upd["callback_query"])
        elif "message" in upd:
            m = upd["message"]
            if "successful_payment" in m:
                await self.paid(con, m)
            elif "text" in m:
                await self.text(con, m)

    async def text(self, con, m: dict) -> None:
        chat = m["chat"]["id"]
        txt = m["text"].strip()
        if txt.startswith("/paysupport"):
            await self.api("sendMessage", chat_id=chat, text=(
                "Вопросы по оплате и возвратам — напишите нам, указав ваш ID из приложения.\n" + self.support_line(con)))
            return
        if txt.startswith("/terms"):
            await self.api("sendMessage", chat_id=chat, text=(
                "Премиум Sipar VPN — доступ к функциям Премиум в приложении на выбранный срок. Оплата Telegram Stars. "
                "Если Премиум не включился — напишите в поддержку, мы включим его или вернём звёзды.\n"
                "Полные условия: https://yunusovshahriyor.github.io/Vpn/terms/\n" + self.support_line(con)))
            return
        user_id, days = None, None
        if txt.startswith("/start"):
            arg = txt[6:].strip()
            if (mt := START_RE.match(arg)):
                user_id, days = int(mt.group(1)), int(mt.group(2)) if mt.group(2) else None
        elif (mt := ID_RE.match(txt)):
            user_id = int(mt.group(1))
        if user_id is None:
            await self.api("sendMessage", chat_id=chat, text=(
                "Здравствуйте! Здесь можно купить Премиум Sipar VPN за звёзды Telegram ⭐\n\n"
                "Откройте приложение → «Премиум» → «Купить», или пришлите сюда ваш ID "
                "(раздел «Премиум», строка «Ваш ID»), например: 1042"))
            return
        if self.find_user(con, user_id) is None:
            await self.api("sendMessage", chat_id=chat, text=f"Аккаунт #{user_id} не найден. Проверьте ID в приложении: «Премиум» → «Ваш ID».")
            return
        plan = next((p for p in db.get_plans(con) if p["days"] == days), None) if days else None
        if plan:
            await self.invoice(con, chat, user_id, plan)
            return
        await self.api("sendMessage", chat_id=chat, text=(
            f"Премиум для аккаунта #{user_id}. Выберите тариф:\n\n"
            "✅ без рекламы\n✅ без ограничения в 1 час\n✅ включение из шторки\n"
            "✅ VPN для выбранных приложений\n✅ автозапуск при включении телефона"),
            reply_markup=self.plans_keyboard(con, user_id))

    async def callback(self, con, q: dict) -> None:
        await self.api("answerCallbackQuery", callback_query_id=q["id"])
        mt = re.match(r"^buy:(\d+):(\d+)$", q.get("data", ""))
        if not mt or "message" not in q:
            return
        user_id, days = int(mt.group(1)), int(mt.group(2))
        plan = next((p for p in db.get_plans(con) if p["days"] == days), None)
        if plan and self.find_user(con, user_id):
            await self.invoice(con, q["message"]["chat"]["id"], user_id, plan)

    async def invoice(self, con, chat: int, user_id: int, plan: dict) -> None:
        stars = stars_for(plan)
        await self.api(
            "sendInvoice", chat_id=chat,
            title=f"Sipar VPN Премиум — {plan_name(plan['days'])}",
            description=f"Премиум для аккаунта #{user_id} на {plan_name(plan['days'])}. Включится сразу после оплаты.",
            payload=json.dumps({"u": user_id, "d": plan["days"], "s": stars}),
            currency="XTR", prices=[{"label": plan_name(plan["days"]), "amount": stars}])

    def check_payload(self, con, payload: str) -> tuple[dict | None, str]:
        try:
            p = json.loads(payload)
            user_id, days, stars = int(p["u"]), int(p["d"]), int(p["s"])
        except (ValueError, KeyError, TypeError):
            return None, "Неверный счёт. Нажмите «Купить» в приложении ещё раз."
        if self.find_user(con, user_id) is None:
            return None, f"Аккаунт #{user_id} не найден."
        plan = next((x for x in db.get_plans(con) if x["days"] == days), None)
        if plan is None or stars_for(plan) != stars:
            return None, "Цена изменилась. Нажмите «Купить» в приложении ещё раз."
        return {"user_id": user_id, "days": days, "stars": stars, "price": plan["price"]}, ""

    async def pre_checkout(self, con, q: dict) -> None:
        ok, err = self.check_payload(con, q.get("invoice_payload", ""))
        if ok and q.get("currency") == "XTR" and q.get("total_amount") == ok["stars"]:
            await self.api("answerPreCheckoutQuery", pre_checkout_query_id=q["id"], ok=True)
        else:
            await self.api("answerPreCheckoutQuery", pre_checkout_query_id=q["id"], ok=False,
                           error_message=err or "Неверная сумма.")

    async def paid(self, con, m: dict) -> None:
        sp = m["successful_payment"]
        charge = sp["telegram_payment_charge_id"]
        if con.execute("SELECT 1 FROM star_payments WHERE charge_id = ?", (charge,)).fetchone():
            return  # the same update again
        try:
            p = json.loads(sp["invoice_payload"])
            user_id, days = int(p["u"]), int(p["d"])
        except (ValueError, KeyError, TypeError):
            log.error("paid with a bad payload: %s", charge)
            return
        stars = int(sp["total_amount"])
        plan = next((x for x in db.get_plans(con) if x["days"] == days), None)
        # The money is taken already: grant even if the account was blocked or prices changed meanwhile.
        try:
            until = db.grant_premium(con, user_id, days, plan["price"] if plan else 0, f"⭐ {stars}", "stars")
        except KeyError:
            log.error("paid for a missing account #%s: %s", user_id, charge)
            until = 0
        pay_id = con.execute("SELECT MAX(id) FROM payments WHERE user_id = ?", (user_id,)).fetchone()[0] if until else None
        con.execute(
            "INSERT INTO star_payments (charge_id, payment_id, user_id, tg_user_id, days, stars, created_at)"
            " VALUES (?, ?, ?, ?, ?, ?, ?)", (charge, pay_id, user_id, m["from"]["id"], days, stars, db.now()))
        self.on_paid()
        if until:
            text = f"Оплата получена, спасибо! ✅\nПремиум для #{user_id} включён до {fmt_date(until)}.\nОткройте приложение — статус обновится."
        else:
            text = "Оплата получена, но аккаунт не найден. Напишите в поддержку — мы всё исправим.\n" + self.support_line(con)
        await self.api("sendMessage", chat_id=m["chat"]["id"], text=text)

    # ---------- admin ----------
    async def refund(self, con, charge: str) -> dict:
        row = con.execute("SELECT * FROM star_payments WHERE charge_id = ?", (charge,)).fetchone()
        if row is None:
            raise KeyError(charge)
        if row["refunded_at"]:
            return dict(row)
        await self.api("refundStarPayment", user_id=row["tg_user_id"], telegram_payment_charge_id=charge)
        db.grant_premium(con, row["user_id"], -row["days"], 0, f"⭐ {row['stars']} баргардонида шуд", "stars")
        con.execute("UPDATE star_payments SET refunded_at = ? WHERE charge_id = ?", (db.now(), charge))
        self.on_paid()
        return dict(con.execute("SELECT * FROM star_payments WHERE charge_id = ?", (charge,)).fetchone())

    # ---------- loop ----------
    async def setup(self) -> None:
        me = await self.api("getMe")
        con = db.connect(self.db_path)
        try:
            db.set_setting(con, "bot_username", me["username"])
        finally:
            con.close()
        await self.api("deleteWebhook")
        await self.api("setMyCommands", commands=[
            {"command": "start", "description": "Купить Премиум"},
            {"command": "paysupport", "description": "Помощь с оплатой"},
            {"command": "terms", "description": "Условия"},
        ])
        log.info("bot @%s ready", me["username"])

    async def poll_once(self, timeout: int = 50) -> int:
        con = db.connect(self.db_path)
        try:
            offset = int(db.get_setting(con, "bot_offset", "0") or 0)
            updates = await self.api("getUpdates", offset=offset, timeout=timeout,
                                     allowed_updates=["message", "callback_query", "pre_checkout_query"])
            for upd in updates:
                try:
                    await self.handle(con, upd)
                except Exception:
                    log.exception("update %s failed", upd.get("update_id"))
                db.set_setting(con, "bot_offset", str(upd["update_id"] + 1))
            return len(updates)
        finally:
            con.close()

    async def run(self) -> None:
        delay = 5
        while True:
            try:
                await self.setup()
                break
            except asyncio.CancelledError:
                raise
            except Exception as e:
                log.warning("bot setup failed: %s", e)
                await asyncio.sleep(delay)
                delay = min(delay * 2, 300)
        delay = 5
        while True:
            try:
                await self.poll_once()
                delay = 5
            except asyncio.CancelledError:
                raise
            except Exception as e:
                log.warning("bot poll failed: %s", e)
                await asyncio.sleep(delay)
                delay = min(delay * 2, 120)
