package tj.sipar.vpn.xray

import android.content.Context
import libv2ray.Libv2ray
import java.io.File

/** One-time initialisation of the gomobile runtime and Xray environment. */
object XrayCore {
    const val PROBE_URL = "https://www.gstatic.com/generate_204"

    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        synchronized(this) {
            if (ready) return
            go.Seq.setContext(context.applicationContext)
            val dir = File(context.filesDir, "xray").apply { mkdirs() }
            copyGeoFiles(context, dir)
            Libv2ray.initCoreEnv(dir.absolutePath, "")
            ready = true
        }
    }

    /**
     * geoip.dat / geosite.dat come inside the library's assets. Copy them next to
     * Xray once per app version so the core reads plain files.
     */
    private fun copyGeoFiles(context: Context, dir: File) {
        val stamp = File(dir, ".version")
        val current = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (stamp.exists() && stamp.readText() == current) return
        for (name in listOf("geoip.dat", "geosite.dat")) {
            runCatching {
                context.assets.open(name).use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
            }
        }
        stamp.writeText(current)
    }

    val version: String get() = runCatching { Libv2ray.checkVersionX() }.getOrDefault("")

    /** Real latency through the proxy, in ms, or null when the server is unreachable. */
    fun measureDelay(context: Context, profile: VlessProfile): Int? {
        init(context)
        return runCatching {
            Libv2ray.measureOutboundDelay(XrayConfig.build(profile, tun = false, bypassRu = false), PROBE_URL)
        }.getOrNull()?.takeIf { it > 0 }?.toInt()
    }
}
