package tj.sipar.vpn

import android.app.Application
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import tj.sipar.vpn.data.AppSettings
import tj.sipar.vpn.data.FASTEST_ID
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.SettingsRepository
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.vpn.SiparVpnService
import tj.sipar.vpn.vpn.Traffic
import tj.sipar.vpn.vpn.VpnController
import tj.sipar.vpn.vpn.VpnState
import tj.sipar.vpn.xray.VlessLink
import tj.sipar.vpn.xray.XrayCore

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SettingsRepository(app)

    val state: StateFlow<VpnState> = VpnController.state
    val traffic: StateFlow<Traffic> = VpnController.traffic

    val settings: StateFlow<AppSettings> =
        repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** id -> latency in ms; -1 = unreachable. */
    private val pings = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _pinging = MutableStateFlow(false)
    val pinging: StateFlow<Boolean> = _pinging

    val servers: StateFlow<List<Server>> = combine(repo.servers, pings) { list, p ->
        list.map { s -> s.copy(pingMs = p[s.id]?.takeIf { it >= 0 }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedServer: StateFlow<Server?> = combine(servers, settings) { list, s -> resolve(list, s.selectedServerId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val xrayVersion: String by lazy { XrayCore.version }

    init {
        viewModelScope.launch {
            val s = repo.settings.first()
            val list = repo.servers.first()
            if (s.autoConnect && list.isNotEmpty() && state.value == VpnState.Disconnected &&
                VpnService.prepare(getApplication()) == null
            ) connect()
            if (list.isNotEmpty()) pingAll()
        }
    }

    /** The fastest server is the one with the lowest measured latency. */
    fun fastest(list: List<Server>): Server? = list.filter { it.pingMs != null }.minByOrNull { it.pingMs!! } ?: list.firstOrNull()

    private fun resolve(list: List<Server>, id: String): Server? =
        if (id == FASTEST_ID) fastest(list) else list.firstOrNull { it.id == id } ?: fastest(list)

    fun connect() {
        val server = selectedServer.value ?: return
        SiparVpnService.connect(getApplication(), server, settings.value.bypassRu)
    }

    fun disconnect() = SiparVpnService.disconnect(getApplication())

    fun selectServer(id: String) {
        viewModelScope.launch {
            repo.setServer(id)
            if (state.value is VpnState.Connected || state.value is VpnState.Connecting) {
                resolve(servers.value, id)?.let { SiparVpnService.connect(getApplication(), it, settings.value.bypassRu) }
            }
        }
    }

    /** Imports links from pasted text; returns the number of new servers. */
    suspend fun import(text: String): Int {
        val links = VlessLink.extractLinks(text)
        if (links.isEmpty()) return 0
        val added = repo.addLinks(links)
        if (added > 0) pingAll()
        return added
    }

    fun removeServer(id: String) = viewModelScope.launch { repo.removeServer(id) }

    fun pingAll() {
        if (_pinging.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _pinging.value = true
            val limit = Semaphore(4)
            repo.servers.first().map { s ->
                async {
                    limit.withPermit {
                        val ms = XrayCore.measureDelay(getApplication(), s.profile) ?: -1
                        pings.update { it + (s.id to ms) }
                    }
                }
            }.awaitAll()
            _pinging.value = false
        }
    }

    fun setAutoConnect(v: Boolean) = viewModelScope.launch { repo.setAutoConnect(v) }
    fun setBypassRu(v: Boolean) = viewModelScope.launch { repo.setBypassRu(v) }
    fun setTheme(v: ThemeMode) = viewModelScope.launch { repo.setTheme(v) }
}
