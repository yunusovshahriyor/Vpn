package tj.sipar.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import tj.sipar.vpn.data.SettingsRepository

/**
 * "Connect when the phone starts". Needs the VPN permission already given (the first connection
 * asks for it) and a server used before; the service itself checks Premium on our servers.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        Thread {
            try {
                val on = runBlocking { SettingsRepository(context).settings.first().connectOnBoot }
                if (on && VpnService.prepare(context) == null && VpnTileService.lastLink(context) != null) {
                    ContextCompat.startForegroundService(
                        context, Intent(context, SiparVpnService::class.java).setAction(SiparVpnService.ACTION_AUTO),
                    )
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
