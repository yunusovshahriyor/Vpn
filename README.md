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

## 1. Сервер бардоштан (5 дақиқа)
VPS-и берун аз Россия (Нидерландия, Финляндия, Олмон, …) бо Ubuntu 22.04/24.04 гиред:

```bash
scp server/install.sh root@SERVER_IP:
ssh root@SERVER_IP
bash install.sh install                 # линк ва QR-код чоп мешавад
bash install.sh add-user "Ali phone"    # калиди алоҳида барои ҳар корбар
bash install.sh del-user "Ali phone"    # бекор кардани калид
bash install.sh list
```
Сайти «ниқоб» бо `--sni` иваз мешавад (пешфарз `www.microsoft.com`).

## 2. Барнома
Линки `vless://...`-ро нусхабардорӣ кунед → **Маконҳо → 📋 Гузоштани линк** → тугмаи пайвастшавӣ.

## Сохтан
```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
./gradlew assembleRelease      # барои нашр (бо калиди худ имзо кунед)
./gradlew testDebugUnitTest    # тестҳои парсер ва конфиг
./gradlew recordPaparazziDebug # скриншотҳои дизайн
```
APK барои ҳар ABI алоҳида сохта мешавад (~20 MB release); `universal` барои ҳама телефонҳо.

`app/libs/libv2ray.aar` аз [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)
(LGPL-3.0) сохта шудааст; барои навсозӣ: `scripts/build-libv2ray.sh` (Go + NDK лозим).

## Сохтор
```
app/src/main/java/tj/sipar/vpn/
├── MainActivity.kt, MainViewModel.kt
├── data/     Server (аз линк), SettingsRepository (DataStore: танзимот + линкҳо)
├── xray/     VlessLink (парсер), XrayConfig (JSON), XrayCore (init, ping)
├── vpn/      SiparVpnService (TUN + Xray), VpnController (ҳолат)
└── ui/       theme/ components/ home/ servers/ settings/ navigation/
server/install.sh   насби Xray + Reality ва идоракунии корбарон
```

## Қадамҳои навбатӣ
1. Backend: ҳисоби корбарон, обуна (Free/Premium), URL-и обуна бо навсозии худкор.
2. Пардохт (Telegram-бот / крипто), маҳдудияти реҷаи ройгон.
3. Per-app (split tunneling), чанд сервер дар як обуна, QR-сканер.

> ⚠️ Дар Россия рекламаи VPN манъ аст ва хизматрасонии VPN талаботи қонунӣ дорад.
> Пеш аз фурӯш бо ҳуқуқшинос маслиҳат кунед.
