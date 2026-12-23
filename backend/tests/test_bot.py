"""The Stars bot against a fake Telegram API."""
import asyncio
import json

import httpx
import pytest
from fastapi.testclient import TestClient

from app import db
from app.bot import Bot
from app.main import create_app
from app.sync import Syncer


class FakeTelegram:
    def __init__(self):
        self.calls = []          # (method, params)
        self.updates = []

    def handler(self, request: httpx.Request) -> httpx.Response:
        method = request.url.path.rsplit("/", 1)[-1]
        params = json.loads(request.content or b"{}")
        self.calls.append((method, params))
        if method == "getMe":
            return httpx.Response(200, json={"ok": True, "result": {"id": 1, "username": "SiparPayBot"}})
        if method == "getUpdates":
            ups = [u for u in self.updates if u["update_id"] >= params.get("offset", 0)]
            return httpx.Response(200, json={"ok": True, "result": ups})
        if method == "refundStarPayment" and params.get("telegram_payment_charge_id") == "bad":
            return httpx.Response(200, json={"ok": False, "description": "CHARGE_NOT_FOUND"})
        return httpx.Response(200, json={"ok": True, "result": True})

    def sent(self, method):
        return [p for m, p in self.calls if m == method]


@pytest.fixture
def setup(tmp_path, monkeypatch):
    path = str(tmp_path / "t.db")
    monkeypatch.setattr("app.config.TRIAL_DAYS", 0)
    tg = FakeTelegram()
    kicks = []
    bot = Bot("123:ABC", path, transport=httpx.MockTransport(tg.handler), on_paid=lambda: kicks.append(1))
    app = create_app(path, syncer=Syncer(path, transport=httpx.MockTransport(lambda r: httpx.Response(200))),
                     run_sync=False, bot=bot)
    client = TestClient(app)
    r = client.post("/v1/register", json={"device_id": "device-123456"})
    h = {"Authorization": f"Bearer {r.json()['token']}"}
    return client, h, bot, tg, path, kicks


def run(coro):
    return asyncio.run(coro)


def feed(bot, tg, *updates):
    base = len(tg.updates) + 1
    for i, u in enumerate(updates):
        tg.updates.append({"update_id": base + i, **u})
    run(bot.poll_once(timeout=0))


def msg(text, chat=777):
    return {"message": {"message_id": 1, "chat": {"id": chat}, "from": {"id": chat}, "text": text}}


def test_buy_link_and_plans_in_stars(setup):
    client, h, bot, tg, path, kicks = setup
    acc = client.get("/v1/account", headers=h).json()
    assert acc["buy_bot"] is False                      # bot not set up yet
    run(bot.setup())
    acc = client.get("/v1/account", headers=h).json()
    assert acc["buy_bot"] is True and acc["buy_url"] == "https://t.me/SiparPayBot?start=u1"
    assert [p["stars"] for p in acc["plans"]] == [71, 178, 571]   # 99/249/799 ₽ at 1.4 ₽ per Star


def test_start_with_plan_sends_invoice_and_payment_grants(setup):
    client, h, bot, tg, path, kicks = setup
    feed(bot, tg, msg("/start u1_d365"))
    inv = tg.sent("sendInvoice")[-1]
    assert inv["currency"] == "XTR" and inv["prices"] == [{"label": "1 год", "amount": 571}]
    payload = inv["payload"]
    # Telegram asks before taking the Stars.
    feed(bot, tg, {"pre_checkout_query": {"id": "q1", "from": {"id": 777}, "currency": "XTR",
                                          "total_amount": 571, "invoice_payload": payload}})
    assert tg.sent("answerPreCheckoutQuery")[-1] == {"pre_checkout_query_id": "q1", "ok": True}
    paid = {"message": {"message_id": 2, "chat": {"id": 777}, "from": {"id": 777}, "successful_payment": {
        "currency": "XTR", "total_amount": 571, "invoice_payload": payload, "telegram_payment_charge_id": "ch1"}}}
    feed(bot, tg, paid)
    feed(bot, tg, paid)                                  # delivered twice: counted once
    acc = client.get("/v1/account", headers=h).json()
    assert acc["plan"] == "premium" and kicks == [1]
    con = db.connect(path)
    pays = con.execute("SELECT days, amount, source, note FROM payments").fetchall()
    assert [tuple(p) for p in pays] == [(365, 799, "stars", "⭐ 571")]
    assert "включён до" in tg.sent("sendMessage")[-1]["text"]


def test_pre_checkout_rejects_changed_price_and_unknown_account(setup):
    client, h, bot, tg, path, kicks = setup
    pc = lambda payload, amount: {"pre_checkout_query": {"id": "q", "from": {"id": 1}, "currency": "XTR",
                                                         "total_amount": amount, "invoice_payload": payload}}
    feed(bot, tg, pc(json.dumps({"u": 1, "d": 30, "s": 5}), 5))
    assert tg.sent("answerPreCheckoutQuery")[-1]["ok"] is False
    feed(bot, tg, pc(json.dumps({"u": 99, "d": 30, "s": 71}), 71))
    assert tg.sent("answerPreCheckoutQuery")[-1]["ok"] is False
    feed(bot, tg, pc("junk", 71))
    assert tg.sent("answerPreCheckoutQuery")[-1]["ok"] is False


def test_id_by_hand_shows_plans_and_button_sends_invoice(setup):
    client, h, bot, tg, path, kicks = setup
    feed(bot, tg, msg("/start"))
    assert "ID" in tg.sent("sendMessage")[-1]["text"]
    feed(bot, tg, msg("#42"))
    assert "не найден" in tg.sent("sendMessage")[-1]["text"]
    feed(bot, tg, msg("1"))
    kb = tg.sent("sendMessage")[-1]["reply_markup"]["inline_keyboard"]
    assert kb[0][0] == {"text": "1 месяц — 71 ⭐", "callback_data": "buy:1:30"}
    feed(bot, tg, {"callback_query": {"id": "c1", "from": {"id": 777}, "data": "buy:1:90",
                                      "message": {"message_id": 3, "chat": {"id": 777}}}})
    assert tg.sent("sendInvoice")[-1]["prices"][0]["amount"] == 178
    feed(bot, tg, msg("/paysupport"))
    assert "Поддержка" in tg.sent("sendMessage")[-1]["text"]


def test_admin_stars_price_and_refund(setup, monkeypatch):
    client, h, bot, tg, path, kicks = setup
    monkeypatch.setenv("SIPAR_ADMIN_USER", "boss")
    con = db.connect(path)
    con.execute("INSERT INTO settings (key, value) VALUES ('admin_user', 'boss')")
    db.set_setting(con, "plans", json.dumps([{"days": 30, "price": 99, "stars": 50}]))
    assert db.plans_for_app(db.get_plans(con))[0]["stars"] == 50
    feed(bot, tg, msg("/start u1_d30"))
    payload = tg.sent("sendInvoice")[-1]["payload"]
    feed(bot, tg, {"message": {"message_id": 2, "chat": {"id": 777}, "from": {"id": 555}, "successful_payment": {
        "currency": "XTR", "total_amount": 50, "invoice_payload": payload, "telegram_payment_charge_id": "ch9"}}})
    assert client.get("/v1/account", headers=h).json()["plan"] == "premium"
    row = run(bot.refund(con, "ch9"))
    assert row["refunded_at"] and tg.sent("refundStarPayment")[-1] == {"user_id": 555, "telegram_payment_charge_id": "ch9"}
    assert client.get("/v1/account", headers=h).json()["plan"] == "free"
    with pytest.raises(KeyError):
        run(bot.refund(con, "nope"))
