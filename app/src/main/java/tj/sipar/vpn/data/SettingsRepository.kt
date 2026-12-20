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
enum class Protocol(val label: String) { WIREGUARD("WireGuard"), OPENVPN("OpenVPN"), IKEV2("IKEv2") }

data class AppSettings(
    val selectedServerId: String = ServerRepository.FASTEST_ID,
    val autoConnect: Boolean = false,
    val killSwitch: Boolean = true,
    val dnsLeakProtection: Boolean = true,
    val protocol: Protocol = Protocol.WIREGUARD,
    val themeMode: ThemeMode = ThemeMode.DARK,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val server = stringPreferencesKey("server")
        val autoConnect = booleanPreferencesKey("auto_connect")
        val killSwitch = booleanPreferencesKey("kill_switch")
        val dns = booleanPreferencesKey("dns_leak")
        val protocol = stringPreferencesKey("protocol")
        val theme = stringPreferencesKey("theme")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            selectedServerId = p[Keys.server] ?: d.selectedServerId,
            autoConnect = p[Keys.autoConnect] ?: d.autoConnect,
            killSwitch = p[Keys.killSwitch] ?: d.killSwitch,
            dnsLeakProtection = p[Keys.dns] ?: d.dnsLeakProtection,
            protocol = p[Keys.protocol]?.let { runCatching { Protocol.valueOf(it) }.getOrNull() } ?: d.protocol,
            themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
        )
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun setServer(id: String) = put(Keys.server, id)
    suspend fun setAutoConnect(v: Boolean) = put(Keys.autoConnect, v)
    suspend fun setKillSwitch(v: Boolean) = put(Keys.killSwitch, v)
    suspend fun setDnsLeakProtection(v: Boolean) = put(Keys.dns, v)
    suspend fun setProtocol(v: Protocol) = put(Keys.protocol, v.name)
    suspend fun setTheme(v: ThemeMode) = put(Keys.theme, v.name)
}
