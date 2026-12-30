package tj.sipar.vpn

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import tj.sipar.vpn.data.AppSettings
import tj.sipar.vpn.data.FASTEST_ID
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.ui.home.HomeScreen
import tj.sipar.vpn.ui.premium.PremiumScreen
import tj.sipar.vpn.ui.servers.ServersScreen
import tj.sipar.vpn.ui.settings.SettingsScreen
import tj.sipar.vpn.ui.theme.SiparTheme
import tj.sipar.vpn.vpn.Traffic
import tj.sipar.vpn.vpn.VpnState

/** Renders every screen to PNG: `./gradlew recordPaparazziDebug`. */
class DesignScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 0.1)

    private fun srv(flag: String, name: String, ping: Int?) = Server.fromLink(
        "vless://8b3c9f0e-2a6d-4c1b-9e7f-1d2c3b4a5f60@203.0.113.10:443?security=reality&sni=www.microsoft.com" +
            "&fp=chrome&pbk=abc&sid=01ab&flow=xtls-rprx-vision&type=tcp#" + java.net.URLEncoder.encode("$flag $name", "UTF-8")
    )!!.copy(pingMs = ping)

    private val servers = listOf(
        srv("🇳🇱", "Amsterdam", 84),
        srv("🇩🇪", "Frankfurt", 97),
        srv("🇫🇮", "Helsinki", 121),
        srv("🇹🇷", "Istanbul", 233),
        srv("🇺🇸", "New York", null),
    ).mapIndexed { i, s -> s.copy(id = "s$i") }
    private val server = servers[1]

    private val fakeRegistry = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
            ) = Unit
        }
    }

    private fun snap(theme: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) =
        paparazzi.snapshot {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeRegistry) {
                SiparTheme(theme) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
            }
        }

    @Test fun home_empty() = snap {
        HomeScreen(VpnState.Disconnected, Traffic(), null, false, {}, {}, {})
    }

    @Test fun home_disconnected() = snap {
        HomeScreen(VpnState.Disconnected, Traffic(), servers[0], true, {}, {}, {})
    }

    @Test fun home_connecting() = snap {
        HomeScreen(VpnState.Connecting(server.name), Traffic(), server, false, {}, {}, {})
    }

    @Test fun home_connected() = snap {
        HomeScreen(
            VpnState.Connected(server.name, System.currentTimeMillis() - 754_000),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
        )
    }

    @Test fun home_connected_light() = snap(ThemeMode.LIGHT) {
        HomeScreen(
            VpnState.Connected(server.name, System.currentTimeMillis() - 754_000),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
        )
    }

    @Test fun servers_empty() = snap {
        ServersScreen(emptyList(), null, FASTEST_ID, false, {}, {}, {}, {})
    }

    @Test fun servers() = snap {
        ServersScreen(servers, servers[0], "s1", false, {}, {}, {}, {})
    }

    private val managed = listOf(
        srv("🇳🇱", "Amsterdam", 84).copy(id = "r1", managed = true),
        srv("🇫🇮", "Helsinki", 121).copy(id = "r2", managed = true),
        srv("🇩🇪", "Frankfurt", null).copy(id = "r3", managed = true, premium = true, locked = true),
        srv("🇹🇷", "Istanbul", null).copy(id = "r4", managed = true, premium = true, locked = true),
        srv("🇺🇸", "New York", null).copy(id = "r5", managed = true, premium = true, locked = true),
    )

    private val freeAccount = tj.sipar.vpn.api.Account(
        userId = 1042, plan = "free", premiumUntil = 0, servers = emptyList(),
        buyUrl = "https://t.me/example", supportUrl = "",
    )

    @Test fun servers_managed() = snap {
        ServersScreen(managed, managed[0], FASTEST_ID, false, {}, {}, {}, {}, managedMode = true)
    }

    @Test fun home_free_plan() = snap {
        HomeScreen(VpnState.Disconnected, Traffic(), managed[0], true, {}, {}, {}, showLocation = false)
    }

    @Test fun premium_free() = snap {
        PremiumScreen(freeAccount, {}, { RedeemResult.Success })
    }

    @Test fun premium_active() = snap {
        PremiumScreen(freeAccount.copy(plan = "premium", premiumUntil = 1_800_000_000), {}, { RedeemResult.Success })
    }

    @Test fun premium_trial() = snap {
        PremiumScreen(freeAccount.copy(plan = "premium", premiumUntil = 1_800_000_000, trial = true), {}, { RedeemResult.Success })
    }

    @Test fun settings() = snap {
        SettingsScreen(AppSettings(), "0.2.0", "Lib v40, Xray-core v26.3.27", {}, {}, {}, {}, language = "tg", onLanguage = {})
    }

    @Test
    fun settings_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { SettingsScreen(AppSettings(), "0.6.0", "", {}, {}, {}, {}, language = "ru", onLanguage = {}) }
    }

    @Test fun home_connected_managed() = snap {
        HomeScreen(
            VpnState.Connected(server.name, System.currentTimeMillis() - 754_000),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
            showLocation = false,
        )
    }

    @Test fun premium_google_tg() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "tg"))
        snap { PremiumScreen(freeAccount.copy(googleEnabled = true), {}, { RedeemResult.Success }, onGoogleSignIn = { null }) }
    }

    @Test fun settings_google() = snap {
        SettingsScreen(AppSettings(), "0.9.0", "", {}, {}, {}, {}, language = "", onLanguage = {}, googleEmail = "user@gmail.com")
    }

    /** Where the banner sits and how big it is: a stand-in box, not a real Yandex ad. */
    @Test fun home_banner_slot() = snap {
        HomeScreen(
            VpnState.Disconnected, Traffic(), managed[0], true, {}, {}, {}, showLocation = false,
            banner = { tj.sipar.vpn.ads.Ads.BannerFrame(showClose = true, onClose = {}) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxWidth().height(100.dp)
                        .background(androidx.compose.ui.graphics.Color.White, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) { androidx.compose.material3.Text("Баннер Yandex · 100 dp", color = androidx.compose.ui.graphics.Color.Gray) }
            }
            },
        )
    }

    @Test fun home_free_countdown_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            HomeScreen(
                VpnState.Connected(server.name, System.currentTimeMillis() - 754_000),
                Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
                showLocation = false, freeEndsAt = System.currentTimeMillis() + (47 * 60 + 12) * 1000L + 500, onWatchAd = {},
            )
        }
    }

    @Test fun home_free_hour_over_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { HomeScreen(VpnState.Disconnected, Traffic(), server, false, {}, {}, {}, showLocation = false, freeLimitHit = true) }
    }

    @Test fun tile_promo_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { tj.sipar.vpn.ui.premium.TilePromoDialog({}, {}) }
    }

    @Test fun premium_free_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { PremiumScreen(freeAccount, {}, { RedeemResult.Success }) }
    }

    @Test fun premium_invite_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru", screenHeight = 3000))
        snap {
            PremiumScreen(
                freeAccount.copy(referral = tj.sipar.vpn.api.Referral("K7Q3MX", invited = 2, days = 3, canEnter = true, shareUrl = "")),
                {}, { RedeemResult.Success },
            )
        }
    }

    @Test fun premium_plans_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru", screenHeight = 3400))
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ru"))
        try { snap {
            PremiumScreen(
                freeAccount.copy(
                    plans = listOf(
                        tj.sipar.vpn.api.Plan(30, 99, 99, 0, false),
                        tj.sipar.vpn.api.Plan(90, 249, 83, 16, false),
                        tj.sipar.vpn.api.Plan(365, 799, 66, 34, true),
                    ),
                    referral = tj.sipar.vpn.api.Referral("K7Q3MX", invited = 2, days = 3, canEnter = true, shareUrl = ""),
                ),
                {}, { RedeemResult.Success },
            )
        } } finally { java.util.Locale.setDefault(before) }
    }

    @Test fun premium_stars_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru", screenHeight = 2600))
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ru"))
        try { snap {
            PremiumScreen(
                freeAccount.copy(
                    plans = listOf(
                        tj.sipar.vpn.api.Plan(30, 99, 99, 0, false, 71),
                        tj.sipar.vpn.api.Plan(90, 249, 83, 16, false, 178),
                        tj.sipar.vpn.api.Plan(365, 799, 66, 34, true, 571),
                    ),
                    buyUrl = "https://t.me/SiparPayBot?start=u1042", buyBot = true, supportUrl = "https://t.me/sipar_vpn",
                ),
                {}, { RedeemResult.Success },
            )
        } } finally { java.util.Locale.setDefault(before) }
    }

    /** A mock of the reminder notifications (the system draws real ones; texts are the app's). */
    @Test fun reminders_mock_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color(0xFF1B1D22)).padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                listOf(
                    R.string.remind_trial_3 to ctx.getString(R.string.remind_text_trial) + " " + ctx.getString(R.string.remind_from_price, "66\u00A0₽"),
                    R.string.remind_premium_1 to ctx.getString(R.string.remind_text_premium),
                    R.string.remind_premium_0 to ctx.getString(R.string.remind_text_ended),
                ).forEach { (title, text) ->
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                        color = androidx.compose.ui.graphics.Color(0xFF2B2E35),
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ) {
                        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxWidth().padding(16.dp)) {
                            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                androidx.compose.material3.Icon(
                                    androidx.compose.ui.res.painterResource(R.drawable.ic_shield), null,
                                    tint = androidx.compose.ui.graphics.Color(0xFF2EE6A6),
                                    modifier = androidx.compose.ui.Modifier.size(16.dp),
                                )
                                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.width(6.dp))
                                androidx.compose.material3.Text("Sipar VPN · сейчас", style = MaterialTheme.typography.labelMedium,
                                    color = androidx.compose.ui.graphics.Color(0xFFB7BCC8))
                            }
                            androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(6.dp))
                            androidx.compose.material3.Text(ctx.getString(title), style = MaterialTheme.typography.titleSmall)
                            androidx.compose.material3.Text(text, style = MaterialTheme.typography.bodyMedium,
                                color = androidx.compose.ui.graphics.Color(0xFFD5D9E2))
                            androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
                            androidx.compose.material3.Text(
                                ctx.getString(if (title == R.string.remind_trial_3) R.string.buy_premium else R.string.extend_premium),
                                style = MaterialTheme.typography.labelLarge, color = androidx.compose.ui.graphics.Color(0xFF8AB4F8),
                            )
                        }
                    }
                }
            }
        }
    }

    private val update = tj.sipar.vpn.api.AppUpdate(15, "0.12.0", "https://t.me/x", "", minCode = 0)

    @Test fun update_dialog_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { tj.sipar.vpn.ui.update.UpdateDialog(update, required = false, onUpdate = {}, onLater = {}) }
    }

    @Test fun update_required_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { tj.sipar.vpn.ui.update.UpdateDialog(update.copy(minCode = 15), required = true, onUpdate = {}, onLater = {}) }
    }

    @Test fun settings_update_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { SettingsScreen(AppSettings(), "0.11.0", "", {}, {}, {}, {}, language = "ru", onLanguage = {}, updateName = "0.12.0") }
    }

    @Test fun announcement_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            tj.sipar.vpn.ui.update.AnnouncementDialog(
                tj.sipar.vpn.api.Announcement(
                    1, "Скидка 50% на год", "Только до воскресенья: Премиум на год за 399 ₽ вместо 799 ₽.",
                    "Купить", "https://t.me/x",
                ),
                onButton = {}, onClose = {},
            )
        }
    }

    @Test fun apps_only_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        val apps = listOf("Instagram", "YouTube", "Telegram", "WhatsApp", "Сбербанк", "Госуслуги", "Яндекс Карты", "Chrome")
            .map { tj.sipar.vpn.ui.apps.AppEntry("pkg." + it.hashCode(), it, null) }
        snap {
            tj.sipar.vpn.ui.apps.AppsScreen(
                tj.sipar.vpn.data.SplitMode.ONLY, apps.take(3).map { it.pkg }.toSet(), apps, { _, _ -> }, {},
            )
        }
    }

    @Test fun settings_split_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            SettingsScreen(
                AppSettings(splitMode = tj.sipar.vpn.data.SplitMode.ONLY, splitApps = setOf("a", "b", "c")),
                "0.11.0", "", {}, {}, {}, {}, language = "ru", onLanguage = {}, onSplit = {},
                onConnectOnBoot = {}, bootLocked = false,
            )
        }
    }

    @Test fun settings_free_locked_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            SettingsScreen(
                AppSettings(), "0.11.0", "", {}, {}, {}, {}, language = "ru", onLanguage = {},
                onSplit = {}, splitLocked = true, onConnectOnBoot = {}, bootLocked = true,
            )
        }
    }

    @Test fun home_failed_support_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            HomeScreen(VpnState.Failed("Сервер не отвечает"), Traffic(), server, false, {}, {}, {}, showLocation = false, onSupport = {})
        }
    }

    @Test fun settings_support_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap {
            SettingsScreen(
                AppSettings(), "0.11.0", "", {}, {}, {}, {}, language = "ru", onLanguage = {},
                onSplit = {}, onConnectOnBoot = {}, onSupport = {},
            )
        }
    }

    // ---- Google Play listing screenshots (framed by docs/play/make_graphics.js) ----
    private fun storeLocale(lang: String) =
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = lang))

    private val storeAccount = freeAccount.copy(
        plans = listOf(
            tj.sipar.vpn.api.Plan(30, 99, 99, 0, false, 71),
            tj.sipar.vpn.api.Plan(90, 249, 83, 16, false, 178),
            tj.sipar.vpn.api.Plan(365, 799, 66, 34, true, 571),
        ),
    )

    private fun storeHome() = snap {
        HomeScreen(
            VpnState.Connected(server.name, System.currentTimeMillis() - 754_000),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
            showLocation = false,
        )
    }

    private fun storeApps() = snap {
        val apps = listOf("Instagram", "YouTube", "Telegram", "WhatsApp", "Chrome", "Discord", "Spotify", "Netflix")
            .map { tj.sipar.vpn.ui.apps.AppEntry("pkg." + it.hashCode(), it, null) }
        tj.sipar.vpn.ui.apps.AppsScreen(tj.sipar.vpn.data.SplitMode.ONLY, apps.take(3).map { it.pkg }.toSet(), apps, { _, _ -> }, {})
    }

    private fun storePremium(lang: String) {
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag(lang))
        try { snap { PremiumScreen(storeAccount, {}, { RedeemResult.Success }) } } finally { java.util.Locale.setDefault(before) }
    }

    private fun storeSettings(lang: String) = snap {
        SettingsScreen(
            AppSettings(splitMode = tj.sipar.vpn.data.SplitMode.ONLY, splitApps = setOf("a", "b", "c"), connectOnBoot = true, autoConnect = true),
            "1.0.0", "", {}, {}, {}, {}, language = lang, onLanguage = {}, onSplit = {}, onConnectOnBoot = {}, onSupport = {},
        )
    }

    @Test fun store_1_home_ru() { storeLocale("ru"); storeHome() }
    @Test fun store_2_apps_ru() { storeLocale("ru"); storeApps() }
    @Test fun store_3_premium_ru() { storeLocale("ru"); storePremium("ru") }
    @Test fun store_4_settings_ru() { storeLocale("ru"); storeSettings("ru") }
    @Test fun store_1_home_en() { storeLocale("en"); storeHome() }
    @Test fun store_2_apps_en() { storeLocale("en"); storeApps() }
    @Test fun store_3_premium_en() { storeLocale("en"); storePremium("en") }
    @Test fun store_4_settings_en() { storeLocale("en"); storeSettings("en") }

    @Test fun vpn_disclosure_ru() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(locale = "ru"))
        snap { tj.sipar.vpn.ui.home.VpnDisclosureDialog({}, {}) }
    }
}
