package tj.sipar.vpn.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Which apps go through the VPN: all, only the chosen ones, or all but the chosen ones. */
enum class SplitMode { ALL, ONLY, EXCEPT }

const val FASTEST_ID = "auto"

data class AppSettings(
    val selectedServerId: String = FASTEST_ID,
    val autoConnect: Boolean = false,
    val bypassRu: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Connect when the phone starts (Premium on our servers). */
    val connectOnBoot: Boolean = false,
    val splitMode: SplitMode = SplitMode.ALL,
    /** Package names chosen for [splitMode]. */
    val splitApps: Set<String> = emptySet(),
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val server = stringPreferencesKey("server")
        val autoConnect = booleanPreferencesKey("auto_connect")
        val bypassRu = booleanPreferencesKey("bypass_ru")
        val theme = stringPreferencesKey("theme")
        val links = stringPreferencesKey("server_links")
        val connectOnBoot = booleanPreferencesKey("connect_on_boot")
        val splitMode = stringPreferencesKey("split_mode")
        val splitApps = stringPreferencesKey("split_apps")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            selectedServerId = p[Keys.server] ?: d.selectedServerId,
            autoConnect = p[Keys.autoConnect] ?: d.autoConnect,
            bypassRu = p[Keys.bypassRu] ?: d.bypassRu,
            themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            connectOnBoot = p[Keys.connectOnBoot] ?: d.connectOnBoot,
            splitMode = p[Keys.splitMode]?.let { runCatching { SplitMode.valueOf(it) }.getOrNull() } ?: d.splitMode,
            splitApps = p[Keys.splitApps].orEmpty().split('\n').filter { it.isNotBlank() }.toSet(),
        )
    }

    /** Servers the user imported, stored as their share links (one per line). */
    val servers: Flow<List<Server>> = context.dataStore.data.map { p ->
        p[Keys.links].orEmpty().lines().filter { it.isNotBlank() }.mapNotNull { Server.fromLink(it) }
    }

    /** Adds new links, returns how many were actually new. */
    suspend fun addLinks(links: List<String>): Int {
        var added = 0
        context.dataStore.edit { p ->
            val current = p[Keys.links].orEmpty().lines().filter { it.isNotBlank() }
            val fresh = links.map { it.trim() }.filter { it !in current }
            added = fresh.size
            p[Keys.links] = (current + fresh).joinToString("\n")
        }
        return added
    }

    suspend fun removeServer(id: String) {
        context.dataStore.edit { p ->
            val left = p[Keys.links].orEmpty().lines().filter { it.isNotBlank() }
                .filterNot { Server.fromLink(it)?.id == id }
            p[Keys.links] = left.joinToString("\n")
            if (p[Keys.server] == id) p[Keys.server] = FASTEST_ID
        }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun setServer(id: String) = put(Keys.server, id)
    suspend fun setAutoConnect(v: Boolean) = put(Keys.autoConnect, v)
    suspend fun setBypassRu(v: Boolean) = put(Keys.bypassRu, v)
    suspend fun setTheme(v: ThemeMode) = put(Keys.theme, v.name)
    suspend fun setConnectOnBoot(v: Boolean) = put(Keys.connectOnBoot, v)
    suspend fun setSplit(mode: SplitMode, apps: Set<String>) {
        context.dataStore.edit {
            it[Keys.splitMode] = mode.name
            it[Keys.splitApps] = apps.sorted().joinToString("\n")
        }
    }
}
