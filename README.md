# Sipar VPN (Android · Kotlin · Jetpack Compose · Xray)

Барномаи VPN барои Android дар асоси **Xray-core** бо протоколи **VLESS + Reality**,
ки ба HTTPS-и оддӣ монанд аст ва аз DPI беҳтар мегузарад.

![Design](docs/design-overview.png)

## Чӣ кор мекунад
- **VLESS + Reality / TLS** (tcp, ws, grpc, xhttp) тавассути Xray-core (`app/libs/libv2ray.aar`)
- Тамоми трафики телефон (IPv4 + IPv6) тавассути TUN → Xray мегузарад, DNS ҳам дар дохили туннел
- **Сайтҳои русӣ мустақим** (`geosite:category-ru`, `geoip:ru`, `.ru/.su/.рф`): бонкҳо ва Госуслуги бе VPN кор мекунанд
- Илова кардани сервер бо линки `vless://` ё матни обуна (Base64) аз буфер
- Санҷиши воқеии ping тавассути прокси, интихоби худкори «макони зудтарин»
- Суръати воқеии трафик (статистикаи Xray), таймер, огоҳинома бо тугмаи «Қатъ кардан»
- Пайвастшавии худкор, Kill switch (тавассути «Always-on VPN»-и Android), мавзӯи торик/равшан
- Забонҳо: англисӣ ва тоҷикӣ

## Архитектура
```
 Барнома ──HTTPS (pin)──► Backend (FastAPI + SQLite)      ◄── sipar-admin (CLI)
    │                        │  ҳар 30 с рӯйхати корбаронро мефиристад
    │                        ▼
    ├──VLESS+Reality──────────────────────► Сервери VPN (exit): Xray + агент
    └──VLESS+Reality──► Relay дар Россия ──► ҳамон exit  (TCP-ро бетағйир мегузаронад)
```
- Барнома бори аввал худкор сабт мешавад (бе парол) ва калиди шахсӣ мегирад.
- **Ройгон:** серверҳои `free`. **Премиум:** ҳамаи серверҳо. Премиум бо **коди активатсия** фаъол мешавад.
- Баъди тамом шудани премиум калид худкор аз серверҳои премиум нест мешавад.

## 1. Backend (як бор)
```bash
curl -fsSLO https://raw.githubusercontent.com/yunusovshahriyor/Vpn/ccr-d5efb66f-tp8cp4/server/install-backend.sh
sudo bash install-backend.sh install --buy-url https://t.me/YOUR_BOT_OR_ACCOUNT
```
Дар охир `sipar.apiUrl` ва `sipar.apiPin` чоп мешаванд: онҳоро ба `local.properties`
(ё `gradle.properties`) гузоред ва барномаро созед. Бе онҳо барнома дар реҷаи «калидҳои худ» кор мекунад.

## 2. Серверҳои VPN (барои ҳар сервер)
```bash
curl -fsSLO https://raw.githubusercontent.com/yunusovshahriyor/Vpn/ccr-d5efb66f-tp8cp4/server/install.sh
sudo bash install.sh install                  # сервери премиум
sudo bash install.sh install --limit 100mbit  # сервери ройгон (суръати умумӣ маҳдуд)
```
Дар охир фармони `sipar-admin add-node ...` чоп мешавад: онро дар сервери backend иҷро кунед
(`--name`, `--country`, `--tier free|premium`-ро иваз кунед). Backend ва як сервери VPN метавонанд дар як VPS бошанд.

**XHTTP.** Агар VLESS+Reality+Vision (TCP) дар шабакаи шумо баста шавад, серверро бо XHTTP насб кунед:
```bash
sudo bash install.sh install --transport xhttp
```
Барнома ҳарду транспортро дастгирӣ мекунад; калид худаш мегӯяд кадомаш.

## 2а. Relay дар Россия (тавсия дода мешавад)
ТСПУ пайвастҳои мустақимро ба IP-ҳои хостингҳои хориҷӣ (Hetzner, DigitalOcean, OVH, …) суст ё баста мекунад.
Relay — VPS-и арзон дар дохили Россия, ки TCP-ро бетағйир ба сервери exit мегузаронад. ТСПУ танҳо
пайваст ба IP-и русиро мебинад. Калидҳои Reality, корбарон ва SNI дар exit мемонанд: relay агент намехоҳад.
```bash
# дар VPS-и русӣ (як relay метавонад якчанд exit-ро дар портҳои гуногун гузаронад):
sudo bash install.sh relay --to <IP-и-exit>           # порти 443 → exit:443
sudo bash install.sh relay --to <IP-и-exit-2> --port 8443
sudo bash install.sh relay-list | relay-del 8443

# дар сервери backend:
sipar-admin add-relay <node-id> --host <IP-и-relay> --port 443 --name "Moscow"
sipar-admin node-set <node-id> --direct off           # ихтиёрӣ: роҳи мустақимро пинҳон кун
```
Барнома дар рӯйхат ҳарду роҳро нишон медиҳад: «Moscow → Amsterdam» (тавассути relay) ва «Amsterdam» (мустақим).
Backend-ро низ беҳтар аст дар VPS-и русӣ гузоред, то барнома ҳамеша ба он расида тавонад.

## 3. Панели веб (аз телефон)
```bash
sipar-admin set-admin          # як бор: логин (admin) ва парол (на камтар аз 10 аломат)
```
Баъд дар браузер: `https://<IP-и-backend>:8443/admin`. Браузер огоҳӣ медиҳад (сертификати худсохт):
«Дополнительно → Перейти». Дар панел: омор ва даромад, ҷустуҷӯи корбар бо ID, +30/+90/+365 рӯз
премиум бо маблағ ва эзоҳ, бекор кардан, блок, кодҳо, ҳолати серверҳо.
Пас аз 5 пароли нодуруст воридшавӣ аз ҳамон IP 15 дақиқа баста мешавад.

## 4. Идоракунӣ аз терминал (`sipar-admin` дар сервери backend)
```bash
sipar-admin stats                         # корбарон, премиум, кодҳо
sipar-admin nodes                         # ҳолати серверҳо ва relay-ҳо
sipar-admin node-set 2 --fp firefox       # fingerprint-и TLS-ро иваз кун (агар ТСПУ chrome-ро бандад)
sipar-admin codes --days 30 --count 20    # кодҳои премиум барои фурӯш
sipar-admin give 1042 --days 30 --amount 199 --note "СБП"   # премиум ба ID-и корбар (ID дар экрани Premium)
sipar-admin ban 1042
```
Фурӯш: корбар пул мефиристад (карта/крипто/Telegram) → шумо код медиҳед → корбар онро дар **Premium** ворид мекунад.

**7 рӯзи ройгон:** ҳар телефони нав ҳангоми аввалин кушодани барнома 7 рӯз премиум мегирад. Насби дубора давраи навро намедиҳад, чунки ID-и телефон (ANDROID_ID) ҳамон мемонад. Корбароне, ки пеш аз навсозӣ ворид шуда буданд, давраи ройгон намегиранд. Корбарони давраи ройгон дар панел бо нишони «Озмоишӣ» намоиш дода мешаванд ва ба «Премиум ҳозир» ҳисоб намешаванд. Агар корбар дар ин давра пардохт кунад, рӯзҳои харидашуда ба рӯзҳои боқимонда илова мешаванд. Шумораи рӯзҳоро иваз кардан ё хомӯш кардан (0):
```bash
sed -i 's/^SIPAR_TRIAL_DAYS=.*//' /etc/sipar/backend.env && echo SIPAR_TRIAL_DAYS=3 >> /etc/sipar/backend.env && systemctl restart sipar-backend
```

## 5. Ворид шудан бо Google (ихтиёрӣ)
Корбар метавонад дар экрани **Премиум** ё **Танзимот** бо Google ворид шавад. Бе он ҳам барнома пурра кор мекунад. Фоидааш ин аст, ки агар корбар телефонро иваз ё сброс кунад, бо ҳамон Google ворид мешавад ва Премиумаш бармегардад. Ҳисоб ба телефоне мегузарад, ки дар он охирин бор ворид шуда буд, ва телефони пешина ба версияи ройгон мегузарад. Аз ҳамин сабаб як Премиумро дар якчанд телефон истифода бурдан намешавад.

Танзим (як бор, дар https://console.cloud.google.com):
1. Лоиҳаи нав созед. Дар **Google Auth Platform → Branding** номи барнома ва почтаи худро нависед. Дар **Audience** «External»-ро интихоб кунед ва **Publish app** кунед.
2. **Clients → Create client → Web application**. Ном: `Sipar backend`. ID-и ин клиент (`…apps.googleusercontent.com`) ҳамон аст, ки дар поён лозим мешавад.
3. **Clients → Create client → Android**. Package: `tj.sipar.vpn`. SHA-1: изи калиди release (`keytool -list -v -keystore sipar-release.p12 -alias sipar`).
4. Дар сервер:
   ```bash
   sed -i 's#^SIPAR_GOOGLE_CLIENT_ID=.*##' /etc/sipar/backend.env && echo 'SIPAR_GOOGLE_CLIENT_ID=<ID-и Web>' >> /etc/sipar/backend.env && systemctl restart sipar-backend
   ```
5. Барномаро бо `-Psipar.googleClientId=<ID-и Web>` созед.

Тугмаи Google танҳо вақте пайдо мешавад, ки ҳам барнома ва ҳам сервер ID-ро доранд.

## 6. Реклама (Yandex)
Ба корбарони ройгон ду намуди рекламаи Yandex нишон дода мешавад:
- **Межстраничная (interstitial):** рекламаи пурраэкран ҳангоми ворид шудан ба барнома, на зудтар аз як бор дар 5 дақиқа. Агар дар 6 сония бор нашавад, нишон дода намешавад, то дертар дар мобайни истифода пайдо нашавад.
- **Баннер:** дар экрани асосӣ, зери «Боргирӣ / Бор кардан». Намуди уфуқӣ (расм дар чап, матн дар рост), баландиаш то 100 dp. То бор шудани реклама ҷой намегирад.

Ба корбарони Премиум, ба корбарони 7 рӯзи ройгон ва дар аввалин кушодани барнома реклама нишон дода намешавад.

**Маҳдудиятҳои нақшаи ройгон** (сабабҳои иловагӣ барои харидани Премиум):
- Пайвастшавӣ ба серверҳои мо пас аз **1 соат** худ ба худ қатъ мешавад ва огоҳинома меояд. Корбар барномаро мекушояд, рекламаро мебинад ва дубора пайваст мешавад. Калидҳое, ки корбар худаш илова кардааст, маҳдуд намешаванд.
- Рекламаи межстраничная дар **ҳар ворид шудан** ба барнома нишон дода мешавад, вале на зудтар аз як бор дар 5 дақиқа.
- Дар зери вақти боқимонда тугмаи **«+1 соат · тамошои реклама»** ҳаст (рекламаи бо мукофот, Rewarded). Агар корбар рекламаро то охир тамошо кунад, ба вақти пайвастшавӣ 1 соат илова мешавад, вале на зиёда аз 3 соат пеш. 5 дақиқа пеш аз хомӯш шудан огоҳинома меояд.
- Тугмаи **панели зуд** (Quick Settings) VPN-ро фаъол ё хомӯш намекунад. Он барномаро мекушояд ва дар он шарҳ медиҳад, ки ин имконияти Премиум аст.

ID-ҳои ҷои реклама ҳангоми сохтани барнома дода мешаванд:
`-Psipar.yandexInterstitial=R-M-XXXXXX-1 -Psipar.yandexBanner=R-M-XXXXXX-2 -Psipar.yandexRewarded=R-M-XXXXXX-3`. Барои санҷиш `demo-interstitial-yandex`, `demo-banner-yandex` ва `demo-rewarded-yandex`-ро истифода баред. Агар ID дода нашавад, ҳамон навъи реклама хомӯш мемонад. Пеш аз нашр ID-ҳои демоиро ҳатман бо ID-ҳои воқеӣ иваз кунед.

## 7. Даъвати дӯстон

Дар бахши «Премиум» ҳар корбар коди даъвати худро мебинад (6 ҳарф, масалан `K7Q3MX`) ва тугмаи «Поделиться» дорад. Дӯст барномаро насб мекунад ва кодро дар ҳамон майдоне ворид мекунад, ки коди активатсия ворид мешавад. Баъд ҳардуи онҳо **3 рӯз Премиум** мегиранд.

Ҳимоя аз фиреб:
- Як корбар коди дӯстро танҳо **як бор** ворид карда метавонад.
- Ин танҳо дар **7 рӯзи аввали** насб ва танҳо дар **телефони нав** кор мекунад.
- Коди худро ворид кардан мумкин нест.
- Даъваткунанда барои ҳадди аксар **50** дӯст мукофот мегирад. Дӯст ҳамеша мукофот мегирад.
- Агар корбар дар 7 рӯзи ройгон бошад, рӯзҳои бонус ба ҳамон давраи ройгон илова мешаванд, ва дар панели админ ӯ ҳамчун «Премиуми пулакӣ» ҳисоб намешавад.

Танзимот дар `/etc/sipar/backend.env`:
```
SIPAR_REFERRAL_DAYS=3        # чанд рӯз Премиум; 0 = даъват хомӯш
SIPAR_SHARE_URL=https://t.me/your_channel   # пайванди боргирӣ дар матни даъват
SIPAR_REFERRAL_WINDOW_DAYS=7
SIPAR_REFERRAL_MAX=50
```
Пас аз тағйир: `systemctl restart sipar-backend`. Дар панели админ, дар саҳифаи корбар, коди даъват, шумораи даъватшудагон ва даъваткунанда нишон дода мешаванд.

## Сохтан
```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
SIPAR_KEYSTORE_PASSWORD=… ./gradlew assembleRelease -Psipar.keystore=/роҳ/sipar-release.p12   # барои нашр
./gradlew testDebugUnitTest    # тестҳои парсер ва конфиг
cd backend && pip install -r requirements.txt pytest && pytest   # тестҳои backend
./gradlew recordPaparazziDebug # скриншотҳои дизайн
```
APK барои ҳар ABI алоҳида сохта мешавад (~31 MB release); `universal` барои ҳама телефонҳо.
Калиди release (`sipar-release.p12`) ва пароли онро ҳеҷ гоҳ гум накунед ва ба git нагузоред: бе онҳо версияи навро болои версияи кӯҳна насб кардан намешавад.

`app/libs/libv2ray.aar` аз [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)
(LGPL-3.0) сохта шудааст; барои навсозӣ: `scripts/build-libv2ray.sh` (Go + NDK лозим).

## Сохтор
```
app/src/main/java/tj/sipar/vpn/
├── MainActivity.kt, MainViewModel.kt
├── data/     Server (аз линк), SettingsRepository (DataStore: танзимот + линкҳо)
├── xray/     VlessLink (парсер), XrayConfig (JSON), XrayCore (init, ping)
├── vpn/      SiparVpnService (TUN + Xray), VpnController (ҳолат)
├── api/      ApiClient (HTTPS + pin), AccountRepository
└── ui/       theme/ components/ home/ servers/ settings/ navigation/
backend/            API (FastAPI), sync бо агентҳо, sipar-admin
node/agent.py       агенти сервери VPN (танҳо stdlib-и Python)
server/install.sh   насби Xray + Reality + агент
server/install-backend.sh   насби backend
```

## Қадамҳои навбатӣ
1. Telegram-бот: фурӯши худкори кодҳо (пардохт → код).
2. Реклама дар реҷаи ройгон.
3. Per-app (split tunneling), QR-сканер, панели веб барои админ.

> ⚠️ Дар Россия рекламаи VPN манъ аст ва хизматрасонии VPN талаботи қонунӣ дорад.
> Пеш аз фурӯш бо ҳуқуқшинос маслиҳат кунед.
