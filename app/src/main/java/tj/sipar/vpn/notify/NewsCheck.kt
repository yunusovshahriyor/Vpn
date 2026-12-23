package tj.sipar.vpn.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import tj.sipar.vpn.MainActivity
import tj.sipar.vpn.R
import tj.sipar.vpn.api.AccountRepository
import tj.sipar.vpn.api.Announcement

/**
 * Announcements marked "notification" in the admin panel reach the phone's notification shade even
 * when the app is closed. There is no push server (no Firebase): every ~3 hours the phone asks the
 * backend for the account and shows the ones it has not shown yet. Shown here = seen: the app does
 * not show them again as a dialog.
 */
object NewsCheck {
    private const val CHANNEL_ID = "news"
    private const val ACTION = "tj.sipar.vpn.NEWS_CHECK"
    const val INTERVAL_MS = 3 * AlarmManager.INTERVAL_HOUR

    /** The same store the app's announcement dialog uses. */
    private fun prefs(context: Context) = context.getSharedPreferences("announcements", Context.MODE_PRIVATE)

    /** Sets the repeating check if it is not set yet (alarms are lost at reboot, app update and force-stop). */
    fun ensureScheduled(context: Context) {
        if (!AccountRepository(context).enabled) return
        if (pending(context, create = false) != null) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        // Inexact: Android batches it with other wake-ups, so it costs next to no battery.
        am.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + INTERVAL_MS, INTERVAL_MS,
            pending(context, create = true)!!,
        )
    }

    private fun pending(context: Context, create: Boolean): PendingIntent? = PendingIntent.getBroadcast(
        context, 200, Intent(context, NewsCheckReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE,
    )

    /** Which announcements to show now: marked push, not seen yet, oldest first. */
    fun toNotify(all: List<Announcement>, seen: Set<String>): List<Announcement> =
        all.filter { it.push && it.id.toString() !in seen }.sortedBy { it.id }

    internal fun check(context: Context) {
        val account = runBlocking {
            withTimeoutOrNull(40_000) { runCatching { AccountRepository(context).refresh() }.getOrNull() }
        } ?: return
        val p = prefs(context)
        val seen = p.getStringSet("seen", emptySet()).orEmpty()
        val news = toNotify(account.announcements, seen)
        if (news.isEmpty()) return
        if (!canNotify(context)) return
        news.forEach { show(context, it) }
        p.edit().putStringSet("seen", seen + news.map { it.id.toString() }).apply()
    }

    private fun canNotify(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_news_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        return Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun show(context: Context, a: Announcement) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val req = (a.id % 10_000).toInt()
        val open = PendingIntent.getActivity(
            context, 1000 + req,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(a.title)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (a.body.isNotBlank()) b.setContentText(a.body).setStyle(NotificationCompat.BigTextStyle().bigText(a.body))
        if (a.buttonText.isNotBlank() && a.buttonUrl.isNotBlank()) {
            val url = PendingIntent.getActivity(
                context, 2000 + req,
                Intent(Intent.ACTION_VIEW, Uri.parse(a.buttonUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, a.buttonText, url)
        }
        nm.notify(1000 + req, b.build())
    }
}

/** Runs the check; after a reboot or an app update it sets the repeating alarm again. */
class NewsCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> NewsCheck.ensureScheduled(context)
                    else -> NewsCheck.check(context)
                }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }
}
