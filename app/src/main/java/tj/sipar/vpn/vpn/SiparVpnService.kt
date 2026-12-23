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
import kotlinx.coroutines.flow.first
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
    private var limitJob: Job? = null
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
        // Started by the app or the tile (ACTION_CONNECT with a link), or by the system: Android's
        // "Always-on VPN" and our start at boot give no link, so the last server is used.
        val byUser = intent?.action == ACTION_CONNECT
        val link = intent?.getStringExtra(EXTRA_LINK) ?: VpnTileService.lastLink(this)
        val parsed = link?.let { Server.fromLink(it) }
        if (parsed == null) {
            VpnController.update(VpnState.Failed(getString(R.string.error_no_server)))
            stopSelfCleanly()
            return START_NOT_STICKY
        }
        VpnTileService.rememberLink(this, parsed.link)
        startInForeground(parsed)
        scope.launch {
            lock.withLock {
                val server = parsed.copy(managed = tj.sipar.vpn.data.FreePlan.isOurServer(this@SiparVpnService, parsed.link))
                val settings = tj.sipar.vpn.data.SettingsRepository(this@SiparVpnService).settings.first()
                // Starting without the user is Premium on our servers (a free session would end
                // after an hour, and Always-on would just start it again).
                if (!byUser && server.managed && tj.sipar.vpn.data.FreePlan.isFree(this@SiparVpnService)) {
                    VpnController.update(VpnState.Failed(getString(R.string.auto_premium_only)))
                    stopSelfCleanly()
                    return@withLock
                }
                val bypassRu = if (intent?.hasExtra(EXTRA_BYPASS_RU) == true) intent.getBooleanExtra(EXTRA_BYPASS_RU, true) else settings.bypassRu
                startTunnel(server, bypassRu)
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun startTunnel(server: Server, bypassRu: Boolean) {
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
            applySplit(builder, server)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
            val pfd = builder.establish() ?: error(getString(R.string.error_permission))
            tun = pfd

            val controller = Libv2ray.newCoreController(callback)
            controller.startLoop(XrayConfig.build(server.profile, tun = true, bypassRu = bypassRu), pfd.fd)
            core = controller

            VpnController.update(VpnState.Connected(server.name, System.currentTimeMillis()))
            VpnController.setFreeLimitHit(false)
            statsJob = scope.launch { collectStats(controller) }
            if (server.managed) startFreeLimit()
        } catch (t: Throwable) {
            Log.e(TAG, "start failed", t)
            stopCore()
            VpnController.update(VpnState.Failed(t.message ?: "Unknown error"))
            stopSelfCleanly()
        }
    }

    /**
     * Free plan: a connection to our servers ends after an hour; Premium (also bought meanwhile)
     * never. The end lives in [VpnController.freeEndsAt], so a rewarded ad can push it out while
     * this waits: the loop re-reads it each time it wakes.
     */
    private fun startFreeLimit() {
        limitJob?.cancel()
        limitJob = scope.launch {
            if (!tj.sipar.vpn.data.FreePlan.isFree(this@SiparVpnService)) return@launch
            VpnController.setFreeEndsAt(System.currentTimeMillis() + tj.sipar.vpn.data.FreePlan.SESSION_MS)
            var warnedFor = 0L
            while (true) {
                val end = VpnController.freeEndsAt.value ?: return@launch
                val left = end - System.currentTimeMillis()
                if (left <= 0) break
                val warn = tj.sipar.vpn.data.FreePlan.WARN_MS
                if (left <= warn && warnedFor != end) {
                    warnedFor = end
                    if (tj.sipar.vpn.data.FreePlan.isFree(this@SiparVpnService)) notifyLimit(warning = true)
                }
                delay(if (left > warn) left - warn else left)
            }
            if (!tj.sipar.vpn.data.FreePlan.isFree(this@SiparVpnService)) {
                VpnController.setFreeEndsAt(null)
                return@launch
            }
            // Flag and notice first: stopping the service cancels this scope.
            VpnController.setFreeLimitHit(true)
            notifyLimit(warning = false)
            limitJob = null // stopTunnel() must not cancel this coroutine while it runs
            lock.withLock { stopTunnel() }
        }
    }

    private fun notifyLimit(warning: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(LIMIT_CHANNEL_ID, getString(R.string.notif_limit_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            LIMIT_NOTIF_ID,
            NotificationCompat.Builder(this, LIMIT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(getString(if (warning) R.string.notif_warn_title else R.string.notif_limit_title))
                .setContentText(getString(if (warning) R.string.notif_warn_text else R.string.notif_limit_text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(getString(if (warning) R.string.notif_warn_text else R.string.notif_limit_text)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /**
     * Per-app VPN. The app itself must stay outside the tunnel (Xray's own sockets would loop):
     * in ONLY mode it simply is not on the list; otherwise it is excluded. Per-app choice is a
     * Premium feature on our servers; a free user there gets the whole phone through the VPN.
     */
    private suspend fun applySplit(builder: Builder, server: Server) {
        val s = tj.sipar.vpn.data.SettingsRepository(this).settings.first()
        val allowed = !(server.managed && tj.sipar.vpn.data.FreePlan.isFree(this))
        val mode = if (allowed) s.splitMode else tj.sipar.vpn.data.SplitMode.ALL
        val apps = s.splitApps - packageName
        // Uninstalled apps throw; skip them. If none of the chosen apps is left, fall back to all.
        fun add(f: (String) -> Unit) = apps.count { runCatching { f(it) }.isSuccess }
        when {
            mode == tj.sipar.vpn.data.SplitMode.ONLY && add { builder.addAllowedApplication(it) } > 0 -> Unit
            mode == tj.sipar.vpn.data.SplitMode.EXCEPT -> {
                builder.addDisallowedApplication(packageName)
                add { builder.addDisallowedApplication(it) }
            }
            else -> builder.addDisallowedApplication(packageName)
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
        limitJob?.cancel()
        limitJob = null
        VpnController.setFreeEndsAt(null)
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
        private const val LIMIT_CHANNEL_ID = "free_limit"
        /** The free plan's warning and cut notice share it: the cut replaces the warning. */
        const val LIMIT_NOTIF_ID = 43
        const val ACTION_CONNECT = "tj.sipar.vpn.CONNECT"
        const val ACTION_DISCONNECT = "tj.sipar.vpn.DISCONNECT"
        /** Started at boot, not by the user. */
        const val ACTION_AUTO = "tj.sipar.vpn.AUTO"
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
