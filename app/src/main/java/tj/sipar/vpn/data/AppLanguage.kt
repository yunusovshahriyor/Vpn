package tj.sipar.vpn.data

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * In-app language choice: "" follows the phone, otherwise "en", "ru" or "tg".
 *
 * Android 13+ keeps the choice itself (per-app language, also visible in
 * system Settings → Apps → Sipar VPN → Language). Older Android has no such
 * thing, so the choice lives in SharedPreferences and every activity/service
 * wraps its base context with [wrap].
 */
object AppLanguage {
    val SUPPORTED = listOf("en", "ru", "tg")

    /** Each language is shown in its own name, so anyone can find theirs. */
    val NATIVE_NAMES = mapOf("en" to "English", "ru" to "Русский", "tg" to "Тоҷикӣ")

    private const val PREFS = "app_language"
    private const val KEY = "tag"

    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val list = context.getSystemService(LocaleManager::class.java).applicationLocales
            return if (list.isEmpty) "" else list[0].language.takeIf { it in SUPPORTED }.orEmpty()
        }
        return stored(context)
    }

    private fun stored(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
            .takeIf { it.isEmpty() || it in SUPPORTED }.orEmpty()

    /** Applies [tag]; the activity is recreated so every screen switches at once. */
    fun set(activity: Activity, tag: String) {
        val clean = tag.takeIf { it in SUPPORTED }.orEmpty()
        if (Build.VERSION.SDK_INT >= 33) {
            // The system recreates the activity by itself.
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (clean.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(clean)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, clean).commit()
            activity.recreate()
        }
    }

    /** For attachBaseContext on Android 12 and older; a no-op on 13+. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = stored(base)
        if (tag.isEmpty()) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
