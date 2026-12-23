package tj.sipar.vpn.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import tj.sipar.vpn.MainActivity
import tj.sipar.vpn.R
import tj.sipar.vpn.api.Account
import tj.sipar.vpn.api.AccountRepository

/**
 * Reminders before Premium (or the welcome trial) ends: 3 days before, 1 day before, and when
 * it has ended. There is no push server: the phone knows the end date from the account and sets
 * alarms itself. Each account refresh sets them again, so buying more time moves them.
 */
object PremiumReminder {
    private const val CHANNEL_ID = "premium_reminders"
    private const val NOTIF_ID = 44
    private const val ACTION = "tj.sipar.vpn.PREMIUM_REMINDER"
    private const val EXTRA_DAYS = "days_left"
    private const val EXTRA_UNTIL = "until"
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Days before the end to remind at; 0 = the end itself. */
    val POINTS = listOf(3, 1, 0)

    /** When each reminder is due (millis), for an end in epoch seconds; only future ones. */
    fun due(untilSec: Long, nowMs: Long): List<Pair<Int, Long>> =
        POINTS.map { d -> d to untilSec * 1000 - d * DAY_MS }.filter { it.second > nowMs }

    fun schedule(context: Context, account: Account?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        POINTS.forEach { am.cancel(pending(context, it, 0L, create = true)) }
        if (account == null || !account.isPremium || account.premiumUntil <= 0) return
        due(account.premiumUntil, System.currentTimeMillis()).forEach { (days, at) ->
            // Inexact is fine (minutes late at worst) and needs no exact-alarm permission.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, days, account.premiumUntil, create = true))
        }
    }

    private fun pending(context: Context, days: Int, until: Long, create: Boolean): PendingIntent {
        val intent = Intent(context, PremiumReminderReceiver::class.java).setAction(ACTION)
            .putExtra(EXTRA_DAYS, days).putExtra(EXTRA_UNTIL, until)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, 100 + days, intent, flags)
    }

    internal fun fire(context: Context, intent: Intent) {
        val days = intent.getIntExtra(EXTRA_DAYS, -1)
        val until = intent.getLongExtra(EXTRA_UNTIL, 0L)
        if (days < 0 || until <= 0) return
        val account = runBlocking { AccountRepository(context).account.first() } ?: return
        // Time was bought (or the account changed) since the alarm was set: nothing to remind.
        if (account.premiumUntil > until) return
        val trial = account.trial || (days == 0 && account.premiumUntil == until && wasTrial(context, until))
        // "From 66 ₽ a month": the cheapest month among the plans set in the admin panel.
        val from = account.plans.minByOrNull { it.perMonth }?.let {
            java.text.NumberFormat.getIntegerInstance().format(it.perMonth) + "\u00A0" + account.currency
        }
        show(context, days, trial, from)
    }

    // After the end the account no longer says "trial"; remember what the period was.
    private fun wasTrial(context: Context, until: Long): Boolean =
        context.getSharedPreferences("premium_reminder", Context.MODE_PRIVATE).getLong("trial_until", 0L) == until

    internal fun rememberTrial(context: Context, account: Account?) {
        if (account?.trial == true) {
            context.getSharedPreferences("premium_reminder", Context.MODE_PRIVATE).edit()
                .putLong("trial_until", account.premiumUntil).apply()
        }
    }

    private fun show(context: Context, days: Int, trial: Boolean, fromPrice: String?) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_premium_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val title = context.getString(
            when (days) {
                3 -> if (trial) R.string.remind_trial_3 else R.string.remind_premium_3
                1 -> if (trial) R.string.remind_trial_1 else R.string.remind_premium_1
                else -> if (trial) R.string.remind_trial_0 else R.string.remind_premium_0
            }
        )
        var text = context.getString(
            if (days == 0) R.string.remind_text_ended else if (trial) R.string.remind_text_trial else R.string.remind_text_premium
        )
        if (trial && fromPrice != null) text += " " + context.getString(R.string.remind_from_price, fromPrice)
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PREMIUM, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NOTIF_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .addAction(0, context.getString(if (trial) R.string.buy_premium else R.string.extend_premium), open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** Fires the reminders, and sets them again after a reboot or an app update (alarms do not survive those). */
class PremiumReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> PremiumReminder.schedule(
                        context, runBlocking { AccountRepository(context).account.first() },
                    )
                    else -> PremiumReminder.fire(context, intent)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
