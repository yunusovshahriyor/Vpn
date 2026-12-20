package tj.sipar.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import tj.sipar.vpn.MainActivity
import tj.sipar.vpn.R
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.ServerRepository

/**
 * Android VpnService that owns the TUN interface.
 *
 * DEMO MODE: the interface is created with a private /24 route only, so real
 * traffic still goes over the normal network and nothing is encrypted yet.
 * Next step: hand the TUN file descriptor to a protocol backend
 * (e.g. WireGuard `com.wireguard.android:tunnel`) and route 0.0.0.0/0.
 */
class SiparVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            stopTunnel()
            return START_NOT_STICKY
        }
        val server = ServerRepository.byId(intent?.getStringExtra(EXTRA_SERVER_ID))
        startTunnel(server)
        return START_STICKY
    }

    private fun startTunnel(server: Server) {
        startInForeground(server)
        tunnelJob?.cancel()
        closeTun()
        VpnController.update(VpnState.Connecting(server))

        tunnelJob = scope.launch {
            try {
                delay(1_200) // stands in for the protocol handshake
                tun = Builder()
                    .setSession("Sipar · ${server.city}")
                    .addAddress(VIRTUAL_IP, 32)
                    .addRoute("10.88.0.0", 24)
                    .setMtu(1280)
                    .establish()
                    ?: error("VPN permission was revoked")

                VpnController.update(VpnState.Connected(server, System.currentTimeMillis(), VIRTUAL_IP))
                measureTraffic()
            } catch (t: Throwable) {
                if (isActive) {
                    VpnController.update(VpnState.Failed(t.message ?: "Unknown error"))
                    stopSelfCleanly()
                }
            }
        }
    }

    private suspend fun measureTraffic() {
        val startRx = TrafficStats.getTotalRxBytes()
        val startTx = TrafficStats.getTotalTxBytes()
        var lastRx = startRx
        var lastTx = startTx
        while (scope.isActive) {
            delay(1_000)
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            VpnController.updateTraffic(
                Traffic(
                    downBytesPerSec = (rx - lastRx).coerceAtLeast(0),
                    upBytesPerSec = (tx - lastTx).coerceAtLeast(0),
                    totalDown = (rx - startRx).coerceAtLeast(0),
                    totalUp = (tx - startTx).coerceAtLeast(0),
                )
            )
            lastRx = rx; lastTx = tx
        }
    }

    private fun stopTunnel() {
        VpnController.update(VpnState.Disconnecting)
        tunnelJob?.cancel()
        closeTun()
        VpnController.updateTraffic(Traffic())
        VpnController.update(VpnState.Disconnected)
        stopSelfCleanly()
    }

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTun() {
        runCatching { tun?.close() }
        tun = null
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTun()
        scope.cancel()
        if (VpnController.state.value !is VpnState.Failed) {
            VpnController.update(VpnState.Disconnected)
        }
        super.onDestroy()
    }

    // ---- Notification ---------------------------------------------------------

    private fun startInForeground(server: Server) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(server), type)
    }

    private fun buildNotification(server: Server): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val disconnect = PendingIntent.getService(
            this, 1, Intent(this, SiparVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText("${server.flag} ${server.country} · ${server.city}")
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_disconnect), disconnect)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "vpn_status"
        private const val NOTIF_ID = 42
        private const val VIRTUAL_IP = "10.88.0.2"
        const val ACTION_CONNECT = "tj.sipar.vpn.CONNECT"
        const val ACTION_DISCONNECT = "tj.sipar.vpn.DISCONNECT"
        const val EXTRA_SERVER_ID = "server_id"

        fun connect(context: Context, serverId: String) {
            val i = Intent(context, SiparVpnService::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra(EXTRA_SERVER_ID, serverId)
            ContextCompat.startForegroundService(context, i)
        }

        fun disconnect(context: Context) {
            context.startService(Intent(context, SiparVpnService::class.java).setAction(ACTION_DISCONNECT))
        }
    }
}
