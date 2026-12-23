package tj.sipar.vpn.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import tj.sipar.vpn.MainActivity
import tj.sipar.vpn.R
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.SettingsRepository

/**
 * Quick Settings tile: one tap connects to the last used server or disconnects.
 * Opens the app when it cannot connect by itself (no VPN permission yet, or never connected).
 */
class VpnTileService : TileService() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(tj.sipar.vpn.data.AppLanguage.wrap(newBase))
    }

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        scope?.cancel()
        scope = MainScope().also { s -> s.launch { VpnController.state.collect { render(it) } } }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    private fun render(state: VpnState) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = when (state) {
            is VpnState.Connected, is VpnState.Connecting -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (state) {
                is VpnState.Connected -> state.serverName
                is VpnState.Connecting -> getString(R.string.tile_connecting)
                is VpnState.Disconnecting -> getString(R.string.tile_disconnecting)
                else -> getString(R.string.tile_off)
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        // Free plan: the tile only opens the app, which explains that it is a Premium feature.
        if (tj.sipar.vpn.data.FreePlan.isFreeNow(applicationContext)) {
            openApp(promo = true)
            return
        }
        when (VpnController.state.value) {
            is VpnState.Connected, is VpnState.Connecting -> SiparVpnService.disconnect(this)
            is VpnState.Disconnecting -> Unit
            else -> connect()
        }
    }

    private fun connect() {
        val server = lastLink(this)?.let { Server.fromLink(it) }
        if (server == null || VpnService.prepare(this) != null) {
            openApp()   // first connection and the VPN permission dialog need the app
            return
        }
        // A small local read; done synchronously so the service starts while the tap still counts.
        val bypassRu = runBlocking { SettingsRepository(applicationContext).settings.first().bypassRu }
        SiparVpnService.connect(applicationContext, server, bypassRu)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp(promo: Boolean = false) {
        // CLEAR_TOP + SINGLE_TOP: reuse a running app (onNewIntent) instead of stacking a second one.
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_TILE_PROMO, promo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, if (promo) 1 else 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val PREFS = "vpn_tile"
        private const val KEY_LAST = "last_link"

        fun rememberLink(context: Context, link: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, link).apply()
        }

        fun lastLink(context: Context): String? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null)
    }
}
