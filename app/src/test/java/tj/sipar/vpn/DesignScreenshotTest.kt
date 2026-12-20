package tj.sipar.vpn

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
import tj.sipar.vpn.data.ServerRepository
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.ui.home.HomeScreen
import tj.sipar.vpn.ui.servers.ServersScreen
import tj.sipar.vpn.ui.settings.SettingsScreen
import tj.sipar.vpn.ui.theme.SiparTheme
import tj.sipar.vpn.vpn.Traffic
import tj.sipar.vpn.vpn.VpnState

/** Renders every screen to PNG: `./gradlew recordPaparazziDebug`. */
class DesignScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 0.1)

    private val server = ServerRepository.byId("de-fra")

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

    @Test fun home_disconnected() = snap {
        HomeScreen(VpnState.Disconnected, Traffic(), ServerRepository.fastest, true, {}, {}, {})
    }

    @Test fun home_connecting() = snap {
        HomeScreen(VpnState.Connecting(server), Traffic(), server, false, {}, {}, {})
    }

    @Test fun home_connected() = snap {
        HomeScreen(
            VpnState.Connected(server, System.currentTimeMillis() - 754_000, "10.88.0.2"),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
        )
    }

    @Test fun home_connected_light() = snap(ThemeMode.LIGHT) {
        HomeScreen(
            VpnState.Connected(server, System.currentTimeMillis() - 754_000, "10.88.0.2"),
            Traffic(downBytesPerSec = 2_457_600, upBytesPerSec = 318_000), server, false, {}, {}, {},
        )
    }

    @Test fun servers() = snap {
        ServersScreen(ServerRepository.servers, "de-fra", {})
    }

    @Test fun settings() = snap {
        SettingsScreen(AppSettings(), "0.1.0", {}, {}, {}, {}, {})
    }
}
