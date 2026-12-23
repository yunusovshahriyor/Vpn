package tj.sipar.vpn

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tj.sipar.vpn.data.AppLanguage
import tj.sipar.vpn.ui.navigation.SiparApp
import tj.sipar.vpn.ui.theme.SiparTheme

class MainActivity : ComponentActivity() {
    companion object {
        /** Opened by a free user's tap on the Quick Settings tile: explain it is a Premium feature. */
        const val EXTRA_TILE_PROMO = "tile_promo"
        /** Opened from a "Premium ends soon" reminder. */
        const val EXTRA_OPEN_PREMIUM = "open_premium"
    }

    private val viewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not when the screen is rebuilt (rotation, language change): the intent is the old one.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings = viewModel.settings.collectAsStateWithLifecycle().value
            SiparTheme(themeMode = settings.themeMode) {
                SiparApp(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_TILE_PROMO, false) == true) viewModel.showTilePromo(true)
        if (intent?.getBooleanExtra(EXTRA_OPEN_PREMIUM, false) == true) viewModel.openPremium(true)
    }

    override fun onStart() {
        super.onStart()
        tj.sipar.vpn.ads.Ads.onAppEntry(this)
        viewModel.reloadSeenNews()
    }

    override fun onStop() {
        tj.sipar.vpn.ads.Ads.onAppLeft(this)
        super.onStop()
    }
}
