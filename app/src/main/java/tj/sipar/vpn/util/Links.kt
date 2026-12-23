package tj.sipar.vpn.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens links from the admin panel (buy, support, announcement buttons, updates).
 *
 * t.me links go straight to the Telegram app as tg:// links: in Russia the t.me website is often
 * blocked or times out in the browser, while the Telegram app itself still connects.
 */
object Links {
    /** https://t.me/name → tg://resolve?domain=name (and +invite, /post, ?start); null = not Telegram. */
    fun telegramUri(url: String): String? {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        if (u.scheme.equals("tg", true)) return url.trim()
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return null
        if (host != "t.me" && host != "telegram.me" && host != "telegram.dog") return null
        val parts = u.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return null
        val query = u.rawQuery?.split('&')?.associate { it.substringBefore('=') to it.substringAfter('=', "") }.orEmpty()
        return when {
            first.startsWith("+") && first.length > 1 -> "tg://join?invite=" + first.drop(1)
            first == "joinchat" && parts.size > 1 -> "tg://join?invite=" + parts[1]
            first == "s" || first == "c" || first == "addstickers" || first == "share" -> null
            !first.matches(Regex("[A-Za-z0-9_]{3,64}")) -> null
            else -> buildString {
                append("tg://resolve?domain=").append(first)
                parts.getOrNull(1)?.takeIf { p -> p.all { it.isDigit() } }?.let { append("&post=").append(it) }
                query["start"]?.takeIf { it.isNotEmpty() }?.let { append("&start=").append(it) }
            }
        }
    }

    /** The intent to start for [url]: the Telegram app when it is installed, else the browser. */
    fun intentFor(context: Context, url: String): Intent {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val tg = telegramUri(url) ?: return web
        val app = Intent(Intent.ACTION_VIEW, Uri.parse(tg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (app.resolveActivity(context.packageManager) != null) app else web
    }

    fun open(context: Context, url: String) {
        if (url.isBlank()) return
        try {
            context.startActivity(intentFor(context, url))
        } catch (_: ActivityNotFoundException) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } catch (_: Exception) {
        }
    }
}
