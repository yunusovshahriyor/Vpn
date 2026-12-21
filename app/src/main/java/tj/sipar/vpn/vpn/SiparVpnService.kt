package tj.sipar.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import tj.sipar.vpn.MainActivity
import tj.sipar.vpn.R
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.xray.XrayConfig
import tj.sipar.vpn.xray.XrayCore

/**
 * Owns the TUN interface and the Xray-core instance.
 *
 * All device traffic (IPv4 + IPv6) is routed into the TUN; Xray reads it
 * through its `tun` inbound and forwards it over VLESS (Reality/TLS).
 * The app itself is excluded from the VPN so Xray's own sockets go
 * straight to the server instead of looping back into the tunnel.
 */
class SiparVpnService : VpnService() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(tj.sipar.vpn.data.AppLanguage.wrap(newBase))
    }


    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var statsJob: Job? = null
    private var tun: ParcelFileDescriptor? = null
    private var core: CoreController? = null

    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(code: Long, msg: String?): Long {
            Log.i(TAG, "xray: $msg")
            return 0
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            scope.launch { lock.withLock { stopTunnel() } }
            return START_NOT_STICKY
        }
        val server = intent?.getStringExtra(EXTRA_LINK)?.let { Server.fromLink(it) }
        if (server == null) {
            VpnController.update(VpnState.Failed(getString(R.string.error_no_server)))
            stopSelfCleanly()
            return START_NOT_STICKY
        }
        val bypassRu = intent.getBooleanExtra(EXTRA_BYPASS_RU, true)
        VpnTileService.rememberLink(this, server.link)
        startInForeground(server)
        scope.launch { lock.withLock { startTunnel(server, bypassRu) } }
        return START_NOT_STICKY
    }

    private fun startTunnel(server: Server, bypassRu: Boolean) {
        stopCore()
        VpnController.update(VpnState.Connecting(server.name))
        try {
            XrayCore.init(this)
            val builder = Builder()
                .setSession(server.name)
                .setMtu(1500)
                .addAddress("10.10.14.1", 30)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd66:6f72:7072::1", 126)
                .addRoute("::", 0)
                .addDnsServer(XrayConfig.DNS_SERVER)
                .addDisallowedApplication(packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
            val pfd = builder.establish() ?: error(getString(R.string.error_permission))
            tun = pfd

            val controller = Libv2ray.newCoreController(callback)
            controller.startLoop(XrayConfig.build(server.profile, tun = true, bypassRu = bypassRu), pfd.fd)
            core = controller

            VpnController.update(VpnState.Connected(server.name, System.currentTimeMillis()))
            statsJob = scope.launch { collectStats(controller) }
        } catch (t: Throwable) {
            Log.e(TAG, "start failed", t)
            stopCore()
            VpnController.update(VpnState.Failed(t.message ?: "Unknown error"))
            stopSelfCleanly()
        }
    }

    /** Xray returns byte counters since the previous query: poll once a second. */
    private suspend fun collectStats(controller: CoreController) {
        var totalDown = 0L
        var totalUp = 0L
        while (scope.isActive) {
            delay(1_000)
            var down = 0L
            var up = 0L
            controller.queryAllOutboundTrafficStats().split(';').forEach { entry ->
                val parts = entry.split(',')
                if (parts.size == 3) {
                    val v = parts[2].toLongOrNull() ?: 0
                    if (parts[1] == "downlink") down += v else if (parts[1] == "uplink") up += v
                }
            }
            totalDown += down; totalUp += up
            VpnController.updateTraffic(Traffic(down, up, totalDown, totalUp))
        }
    }

    private fun stopCore() {
        statsJob?.cancel()
        statsJob = null
        runCatching { core?.stopLoop() }
        core = null
        runCatching { tun?.close() }
        tun = null
    }

    private fun stopTunnel() {
        VpnController.update(VpnState.Disconnecting)
        stopCore()
        VpnController.updateTraffic(Traffic())
        VpnController.update(VpnState.Disconnected)
        stopSelfCleanly()
    }

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        scope.launch { lock.withLock { stopTunnel() } }
    }

    override fun onDestroy() {
        stopCore()
        scope.cancel()
        if (VpnController.state.value !is VpnState.Failed) {
            VpnController.updateTraffic(Traffic())
            VpnController.update(VpnState.Disconnected)
        }
        super.onDestroy()
    }

    // ---- Notification ---------------------------------------------------------

    private fun startInForeground(server: Server) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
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
            .setContentText("${server.flag} ${server.name}")
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_disconnect), disconnect)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val TAG = "SiparVpn"
        private const val CHANNEL_ID = "vpn_status"
        private const val NOTIF_ID = 42
        const val ACTION_CONNECT = "tj.sipar.vpn.CONNECT"
        const val ACTION_DISCONNECT = "tj.sipar.vpn.DISCONNECT"
        const val EXTRA_LINK = "link"
        const val EXTRA_BYPASS_RU = "bypass_ru"

        fun connect(context: Context, server: Server, bypassRu: Boolean) {
            val i = Intent(context, SiparVpnService::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra(EXTRA_LINK, server.link)
                .putExtra(EXTRA_BYPASS_RU, bypassRu)
            ContextCompat.startForegroundService(context, i)
        }

        fun disconnect(context: Context) {
            context.startService(Intent(context, SiparVpnService::class.java).setAction(ACTION_DISCONNECT))
        }
    }
}
