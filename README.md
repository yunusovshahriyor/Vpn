# Sipar VPN (Android · Kotlin · Jetpack Compose)

Барномаи VPN барои Android. Марҳилаи аввал: **дизайн ва сохтори барнома**.

![Design](docs/design-overview.png)

## Технологияҳо
- Kotlin 2.0, Jetpack Compose + Material 3
- Navigation Compose, DataStore (танзимот), Coroutines/StateFlow
- `VpnService` бо foreground notification
- Paparazzi — скриншот-тестҳои дизайн
- minSdk 26, targetSdk 35. Забонҳо: англисӣ ва тоҷикӣ (`values-tg`)

## Сохтор
```
app/src/main/java/tj/sipar/vpn/
├── MainActivity.kt, MainViewModel.kt
├── data/        Server, ServerRepository, SettingsRepository (DataStore)
├── vpn/         SiparVpnService (VpnService), VpnController (ҳолат)
└── ui/
    ├── theme/       рангҳо, шрифт, шаклҳо, SiparTheme
    ├── components/  PowerButton, ServerRow, StatTile, ...
    ├── home/ servers/ settings/   экранҳо
    └── navigation/  SiparApp (bottom navigation)
```

## Сохтан
```bash
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug/
./gradlew recordPaparazziDebug   # скриншотҳои дизайн
```

## Ҳолати кунунӣ ва қадамҳои навбатӣ
⚠️ Ҳоло `SiparVpnService` дар **реҷаи демо** кор мекунад: интерфейси TUN сохта
мешавад (нишонаи 🔑 VPN дар Android пайдо мешавад), аммо трафик ҳанӯз рамзгузорӣ
намешавад ва ба сервер намеравад.

Қадамҳои навбатӣ:
1. Пайваст кардани протокол — WireGuard (`com.wireguard.android:tunnel`) ва роути `0.0.0.0/0`.
2. Backend барои рӯйхати серверҳо ва калидҳо (ба ҷои `ServerRepository`-и статикӣ).
3. Kill switch (Always-on VPN + «Block connections without VPN»), split tunneling.
4. Санҷиши ping-и воқеӣ, onboarding, обуна (premium).
