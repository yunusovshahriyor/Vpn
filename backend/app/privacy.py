"""Public privacy policy page: /privacy (Russian), /privacy?lang=en, /privacy?lang=tg.

Google Play asks for a privacy policy URL, and for a web page where a user can ask to delete
their data: the "#delete" section of this page. Keep the text true to what the app and the
servers really do; change it together with them.
"""
import html

from fastapi import FastAPI, Request
from fastapi.responses import HTMLResponse

from . import db

UPDATED = {"ru": "23 декабря 2026 г.", "en": "December 23, 2026", "tg": "23 декабри 2026"}

# Each section: (anchor, title, body HTML). {contact} is filled in at request time.
TEXT = {
"ru": dict(
    title="Политика конфиденциальности Sipar VPN",
    updated="Последнее обновление",
    sections=[
        ("", "Коротко", """
<p>Sipar VPN — приложение для Android, которое шифрует интернет-соединение. Мы собираем минимум данных,
нужных для работы сервиса: идентификатор устройства, данные аккаунта и подписки.
<b>Мы не записываем, какие сайты вы открываете, и не храним содержимое вашего трафика.</b>
Мы не продаём ваши данные.</p>"""),
        ("data", "Какие данные мы собираем", """
<ul>
<li><b>Идентификатор устройства</b> (Android ID приложения). Нужен, чтобы создать аккаунт без регистрации
и выдать пробный период один раз на устройство.</li>
<li><b>Данные аккаунта:</b> внутренний номер (ID), ключ доступа к VPN-серверам, дата создания и последнего
входа, статус и срок Премиума, ваш код приглашения и кто вас пригласил, использованные коды активации,
записи об оплатах (срок и сумма).</li>
<li><b>Аккаунт Google</b> — только если вы сами нажали «Войти через Google»: адрес e-mail и идентификатор
аккаунта Google. Нужны, чтобы перенести Премиум на новый телефон.</li>
<li><b>IP-адрес</b> — серверы видят его во время соединения, иначе соединение невозможно. Сервер аккаунтов
не ведёт журнал запросов, а VPN-серверы не ведут журнал подключений.</li>
</ul>"""),
        ("not", "Чего мы не собираем", """
<ul>
<li>Какие сайты и приложения вы открываете, DNS-запросы, содержимое трафика.</li>
<li>Список приложений для функции «Приложения через VPN» — он хранится только на вашем телефоне.</li>
<li>Контакты, фото, геолокацию, номер телефона.</li>
</ul>"""),
        ("ads", "Реклама", """
<p>В бесплатной версии показывается реклама Рекламной сети Яндекса (Yandex Mobile Ads SDK). Для показа и
подсчёта рекламы SDK Яндекса может получать рекламный идентификатор устройства, сведения об устройстве и
IP-адрес — согласно <a href="https://yandex.ru/legal/confidential/">политике конфиденциальности Яндекса</a>.
Пользователям Премиум реклама не показывается. Рекламный идентификатор можно сбросить или отключить
в настройках Android.</p>"""),
        ("use", "Зачем используются данные", """
<ul>
<li>чтобы подключать вас к VPN-серверам и применять ограничения бесплатного тарифа;</li>
<li>чтобы выдавать и продлевать Премиум, учитывать оплаты, коды и приглашения;</li>
<li>чтобы показывать уведомления: об окончании Премиума, о новой версии, наши объявления;</li>
<li>чтобы отвечать вам в поддержке и защищать сервис от злоупотреблений.</li>
</ul>"""),
        ("share", "Кому передаются данные", """
<p>Мы не продаём и не передаём ваши данные для чужой рекламы. Данные хранятся на наших серверах
(хостинг в Нидерландах). Сторонние сервисы получают данные только в описанных выше случаях:
Яндекс — для рекламы, Google — при входе через Google. Данные могут быть раскрыты, если этого
требует применимый закон.</p>"""),
        ("keep", "Сколько хранятся данные", """
<p>Данные аккаунта хранятся, пока вы пользуетесь приложением. Если устройство не подключалось 30 дней
(и нет Премиума), его ключ удаляется с VPN-серверов. По вашему запросу мы удаляем аккаунт (см. ниже).</p>"""),
        ("delete", "Как удалить свои данные", """
<p>Напишите нам в поддержку {contact} и укажите ваш ID (он есть в приложении: раздел «Премиум», строка
«Ваш ID»). В течение 30 дней мы удалим ваш аккаунт: ключ VPN, e-mail и связь с Google, код приглашения
и идентификатор устройства в аккаунте. После этого Премиум на этом аккаунте восстановить нельзя.</p>
<p>Что остаётся: обезличенные записи об оплатах (для учёта, без связи с вами) и отметка о том, что
устройство уже получало пробный период, — чтобы пробный период выдавался один раз.</p>"""),
        ("security", "Безопасность", """
<p>Приложение связывается с сервером только по HTTPS с проверкой сертификата сервера. Ключ входа
в аккаунт хранится на сервере только в виде хеша. VPN-соединение шифруется (VLESS + Reality).</p>"""),
        ("children", "Дети", """
<p>Приложение не предназначено для детей младше 13 лет, и мы сознательно не собираем их данные.</p>"""),
        ("changes", "Изменения", """
<p>Мы можем обновлять эту политику. Новая версия публикуется на этой странице с новой датой.</p>"""),
        ("contact", "Связаться с нами", "<p>{contact_block}</p>"),
    ],
    contact_link="через Telegram",
    contact_none="через кнопку «Поддержка» в настройках приложения",
),
"en": dict(
    title="Sipar VPN Privacy Policy",
    updated="Last updated",
    sections=[
        ("", "In short", """
<p>Sipar VPN is an Android app that encrypts your internet connection. We collect the minimum the service
needs: a device identifier, account and subscription data.
<b>We do not record which sites you visit and do not store the content of your traffic.</b>
We do not sell your data.</p>"""),
        ("data", "Data we collect", """
<ul>
<li><b>Device identifier</b> (the app's Android ID): to create an account without sign-up and to give the
free trial once per device.</li>
<li><b>Account data:</b> internal number (ID), access key for the VPN servers, creation and last-seen dates,
Premium status and term, your invite code and who invited you, activation codes used, payment records
(term and amount).</li>
<li><b>Google account</b> — only if you tap "Sign in with Google": e-mail address and Google account ID,
used to move Premium to a new phone.</li>
<li><b>IP address</b> — servers see it while you are connected; a connection is impossible otherwise.
The account server keeps no request log, and the VPN servers keep no connection log.</li>
</ul>"""),
        ("not", "Data we do not collect", """
<ul>
<li>Which sites and apps you use, DNS queries, the content of your traffic.</li>
<li>The list of apps for "Apps through VPN" — it stays on your phone.</li>
<li>Contacts, photos, location, phone number.</li>
</ul>"""),
        ("ads", "Advertising", """
<p>The free version shows ads from the Yandex Advertising Network (Yandex Mobile Ads SDK). To show and count
ads, the Yandex SDK may receive the device's advertising ID, device information and IP address, under
<a href="https://yandex.ru/legal/confidential/">Yandex's privacy policy</a>. Premium users see no ads.
You can reset or turn off the advertising ID in Android settings.</p>"""),
        ("use", "How we use data", """
<ul>
<li>to connect you to the VPN servers and apply the free plan's limits;</li>
<li>to grant and extend Premium and to track payments, codes and invites;</li>
<li>to send notifications: Premium ending, a new app version, our announcements;</li>
<li>to answer you in support and to protect the service from abuse.</li>
</ul>"""),
        ("share", "Sharing", """
<p>We do not sell your data or share it for others' advertising. Data is stored on our servers (hosted in
the Netherlands). Third parties receive data only as described above: Yandex for ads, Google when you sign
in with Google. Data may be disclosed where applicable law requires it.</p>"""),
        ("keep", "Retention", """
<p>Account data is kept while you use the app. If a device has not connected for 30 days (and has no
Premium), its key is removed from the VPN servers. On request we delete the account (see below).</p>"""),
        ("delete", "Deleting your data", """
<p>Write to us {contact} with your ID (shown in the app: "Premium" tab, "Your ID"). Within 30 days we delete
your account: the VPN key, e-mail and Google link, invite code and the device identifier in the account.
Premium on that account cannot be restored afterwards.</p>
<p>What remains: anonymised payment records (for accounting, not linked to you) and a mark that the device
has already had the free trial, so the trial is given only once.</p>"""),
        ("security", "Security", """
<p>The app talks to the server only over HTTPS with the server's certificate pinned. The account sign-in key
is stored on the server only as a hash. The VPN connection is encrypted (VLESS + Reality).</p>"""),
        ("children", "Children", """
<p>The app is not intended for children under 13, and we do not knowingly collect their data.</p>"""),
        ("changes", "Changes", """
<p>We may update this policy. A new version is published on this page with a new date.</p>"""),
        ("contact", "Contact", "<p>{contact_block}</p>"),
    ],
    contact_link="on Telegram",
    contact_none="through the \"Support\" button in the app's settings",
),
"tg": dict(
    title="Сиёсати махфияти Sipar VPN",
    updated="Охирин навсозӣ",
    sections=[
        ("", "Мухтасар", """
<p>Sipar VPN барномаи Android аст, ки пайвасти интернетро рамзгузорӣ мекунад. Мо танҳо ҳадди ақали
маълумотро ҷамъ мекунем, ки барои кори хизмат лозим аст: шиносаи дастгоҳ, маълумоти аккаунт ва обуна.
<b>Мо сабт намекунем, ки шумо кадом сайтҳоро мекушоед, ва мазмуни трафики шуморо нигоҳ намедорем.</b>
Мо маълумоти шуморо намефурӯшем.</p>"""),
        ("data", "Кадом маълумотро ҷамъ мекунем", """
<ul>
<li><b>Шиносаи дастгоҳ</b> (Android ID-и барнома): барои сохтани аккаунт бе бақайдгирӣ ва додани давраи
озмоишӣ танҳо як бор ба ҳар дастгоҳ.</li>
<li><b>Маълумоти аккаунт:</b> рақами дохилӣ (ID), калиди дастрасӣ ба серверҳои VPN, санаи сохтан ва
вуруди охирин, ҳолат ва мӯҳлати Премиум, коди даъвати шумо ва кӣ шуморо даъват кардааст, кодҳои
фаъолсозии истифодашуда, сабтҳои пардохт (мӯҳлат ва маблағ).</li>
<li><b>Аккаунти Google</b> — танҳо агар худатон «Ворид шудан бо Google»-ро пахш кунед: e-mail ва ID-и
аккаунти Google, барои гузаронидани Премиум ба телефони нав.</li>
<li><b>IP-суроға</b> — серверҳо онро ҳангоми пайвастшавӣ мебинанд, вагарна пайваст ғайриимкон аст.
Сервери аккаунтҳо дархостҳоро сабт намекунад ва серверҳои VPN пайвастҳоро сабт намекунанд.</li>
</ul>"""),
        ("not", "Чиро ҷамъ намекунем", """
<ul>
<li>Кадом сайтҳо ва барномаҳоро истифода мебаред, дархостҳои DNS, мазмуни трафик.</li>
<li>Рӯйхати барномаҳо барои «Барномаҳо тавассути VPN» — он танҳо дар телефони шумост.</li>
<li>Контактҳо, аксҳо, ҷойгиршавӣ, рақами телефон.</li>
</ul>"""),
        ("ads", "Реклама", """
<p>Дар версияи ройгон рекламаи Шабакаи рекламавии Яндекс (Yandex Mobile Ads SDK) нишон дода мешавад.
Барои нишон додан ва ҳисоб кардани реклама SDK-и Яндекс метавонад шиносаи рекламавии дастгоҳ, маълумот
дар бораи дастгоҳ ва IP-суроғаро гирад — мувофиқи
<a href="https://yandex.ru/legal/confidential/">сиёсати махфияти Яндекс</a>. Ба корбарони Премиум
реклама нишон дода намешавад. Шиносаи рекламавиро дар танзимоти Android бозсозӣ ё хомӯш кардан мумкин аст.</p>"""),
        ("use", "Маълумот барои чӣ истифода мешавад", """
<ul>
<li>барои пайваст кардани шумо ба серверҳои VPN ва татбиқи маҳдудиятҳои тарифи ройгон;</li>
<li>барои додан ва дароз кардани Премиум, ҳисоби пардохтҳо, кодҳо ва даъватҳо;</li>
<li>барои фиристодани уведомленияҳо: анҷоми Премиум, версияи нав, эълонҳои мо;</li>
<li>барои ҷавоб додан дар дастгирӣ ва ҳифзи хизмат аз сӯистифода.</li>
</ul>"""),
        ("share", "Ба кӣ дода мешавад", """
<p>Мо маълумоти шуморо намефурӯшем ва барои рекламаи дигарон намедиҳем. Маълумот дар серверҳои мо
(хостинг дар Нидерландия) нигоҳ дошта мешавад. Хизматҳои беруна маълумотро танҳо дар ҳолатҳои дар боло
зикршуда мегиранд: Яндекс — барои реклама, Google — ҳангоми вуруд бо Google. Агар қонун талаб кунад,
маълумот метавонад ошкор карда шавад.</p>"""),
        ("keep", "Мӯҳлати нигоҳдорӣ", """
<p>Маълумоти аккаунт то он даме нигоҳ дошта мешавад, ки шумо барномаро истифода мебаред. Агар дастгоҳ 30 рӯз
пайваст нашавад (ва Премиум надошта бошад), калиди он аз серверҳои VPN нест карда мешавад. Бо дархости шумо
аккаунтро нест мекунем (нигаред ба поён).</p>"""),
        ("delete", "Чӣ тавр маълумоти худро нест кардан", """
<p>Ба дастгирии мо {contact} нависед ва ID-и худро нишон диҳед (дар барнома: бахши «Премиум», сатри
«Ваш ID»). Дар давоми 30 рӯз аккаунти шуморо нест мекунем: калиди VPN, e-mail ва пайванд бо Google, коди
даъват ва шиносаи дастгоҳ дар аккаунт. Баъд аз ин Премиуми ин аккаунтро барқарор кардан мумкин нест.</p>
<p>Чӣ боқӣ мемонад: сабтҳои беномшудаи пардохт (барои ҳисоб, бе пайванд бо шумо) ва қайде, ки дастгоҳ
аллакай давраи озмоишӣ гирифтааст — то давраи озмоишӣ танҳо як бор дода шавад.</p>"""),
        ("security", "Бехатарӣ", """
<p>Барнома бо сервер танҳо тавассути HTTPS бо санҷиши сертификати сервер пайваст мешавад. Калиди вуруд ба
аккаунт дар сервер танҳо ҳамчун хеш нигоҳ дошта мешавад. Пайвасти VPN рамзгузорӣ мешавад (VLESS + Reality).</p>"""),
        ("children", "Кӯдакон", """
<p>Барнома барои кӯдакони то 13-сола пешбинӣ нашудааст ва мо дидаю дониста маълумоти онҳоро ҷамъ намекунем.</p>"""),
        ("changes", "Тағйирот", """
<p>Мо метавонем ин сиёсатро навсозӣ кунем. Версияи нав дар ҳамин саҳифа бо санаи нав нашр мешавад.</p>"""),
        ("contact", "Тамос бо мо", "<p>{contact_block}</p>"),
    ],
    contact_link="тавассути Telegram",
    contact_none="тавассути тугмаи «Поддержка» дар танзимоти барнома",
),
}

CSS = """
:root { color-scheme: dark; }
body { margin: 0; background: #0b1020; color: #e6e9f5; font: 16px/1.6 -apple-system, "Segoe UI", Roboto, sans-serif; }
main { max-width: 760px; margin: 0 auto; padding: 28px 20px 60px; }
h1 { font-size: 26px; line-height: 1.25; margin: 8px 0 4px; }
h2 { font-size: 19px; margin: 30px 0 8px; color: #fff; }
p, li { color: #c3c9de; } b { color: #fff; }
a { color: #2ee6a6; }
ul { padding-left: 22px; } li { margin: 6px 0; }
.muted { color: #8a93b2; font-size: 14px; }
.langs { display: flex; gap: 8px; } .langs a { padding: 4px 10px; border-radius: 8px; background: #161d36; text-decoration: none; }
.langs a.on { background: #2ee6a6; color: #0b1020; font-weight: 600; }
section:target { background: #131a33; border-radius: 12px; padding: 4px 14px; margin: 0 -14px; }
"""


def render(lang: str, support_url: str, href=lambda k: f"?lang={k}", texts=None, updated=None,
           privacy_url: str = "/privacy") -> str:
    """One policy page; texts/updated default to the privacy policy (terms.py passes its own)."""
    texts, updated = texts or TEXT, updated or UPDATED
    t = texts.get(lang) or texts["ru"]
    lang = lang if lang in texts else "ru"
    if support_url:
        u = html.escape(support_url, quote=True)
        contact = f'<a href="{u}">{t["contact_link"]}</a>'
        contact_block = f'<a href="{u}">{html.escape(support_url)}</a>'
    else:
        contact = contact_block = t["contact_none"]
    langs = "".join(
        f'<a href="{href(k)}"{" class=on" if k == lang else ""}>{n}</a>'
        for k, n in (("ru", "Русский"), ("en", "English"), ("tg", "Тоҷикӣ")))
    body = "".join(
        f'<section{f" id={a}" if a else ""}><h2>{title}</h2>'
        f'{txt.format(contact=contact, contact_block=contact_block, privacy=html.escape(privacy_url, quote=True))}</section>'
        for a, title, txt in t["sections"])
    return (f'<!DOCTYPE html><html lang="{lang}"><head><meta charset="utf-8">'
            f'<meta name="viewport" content="width=device-width, initial-scale=1">'
            f'<title>{t["title"]}</title><style>{CSS}</style></head><body><main>'
            f'<nav class="langs">{langs}</nav><h1>{t["title"]}</h1>'
            f'<div class="muted">{t["updated"]}: {updated[lang]}</div>{body}</main></body></html>')


def write_static(out_dir: str, support_url: str, texts=None, updated=None, privacy_url: str = "/privacy") -> None:
    """The same page as files for a static host (GitHub Pages): index.html (ru), en.html, tg.html."""
    import pathlib
    names = {"ru": "index.html", "en": "en.html", "tg": "tg.html"}
    d = pathlib.Path(out_dir)
    d.mkdir(parents=True, exist_ok=True)
    for lang, name in names.items():
        page = render(lang, support_url, href=lambda k: names[k], texts=texts, updated=updated,
                      privacy_url=privacy_url + ("" if lang == "ru" else names[lang]))
        (d / name).write_text(page, encoding="utf-8")


PAGE_HEADERS = {
    "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'",
    "X-Content-Type-Options": "nosniff",
    "Cache-Control": "public, max-age=3600",
}


if __name__ == "__main__":
    # python -m app.privacy <docs_dir> <support_url>: writes <docs_dir>/privacy and <docs_dir>/terms
    import sys
    from . import terms
    out, support = sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else ""
    write_static(out + "/privacy", support)
    write_static(out + "/terms", support, terms.TEXT, terms.UPDATED, privacy_url="../privacy/")


def install(app: FastAPI, get_db) -> None:
    from fastapi import Depends

    @app.get("/privacy", response_class=HTMLResponse)
    def privacy(request: Request, lang: str = "ru", con=Depends(get_db)):
        page = render(lang, db.get_links(con)["support_url"])
        return HTMLResponse(page, headers=PAGE_HEADERS)

    @app.get("/terms", response_class=HTMLResponse)
    def terms_page(request: Request, lang: str = "ru", con=Depends(get_db)):
        from . import terms
        page = render(lang, db.get_links(con)["support_url"], texts=terms.TEXT, updated=terms.UPDATED,
                      privacy_url="/privacy" + ("" if lang == "ru" else f"?lang={lang}"))
        return HTMLResponse(page, headers=PAGE_HEADERS)
