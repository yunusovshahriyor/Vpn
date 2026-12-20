package tj.sipar.vpn

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tj.sipar.vpn.data.AppSettings
import tj.sipar.vpn.data.Protocol
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.ServerRepository
import tj.sipar.vpn.data.SettingsRepository
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.vpn.SiparVpnService
import tj.sipar.vpn.vpn.Traffic
import tj.sipar.vpn.vpn.VpnController
import tj.sipar.vpn.vpn.VpnState

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SettingsRepository(app)

    val servers: List<Server> = ServerRepository.servers
    val state: StateFlow<VpnState> = VpnController.state
    val traffic: StateFlow<Traffic> = VpnController.traffic

    val settings: StateFlow<AppSettings> =
        repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val selectedServer: StateFlow<Server> = settings
        .map { ServerRepository.byId(it.selectedServerId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerRepository.fastest)

    fun connect() = SiparVpnService.connect(getApplication(), settings.value.selectedServerId)
    fun disconnect() = SiparVpnService.disconnect(getApplication())

    fun selectServer(id: String) {
        viewModelScope.launch {
            repo.setServer(id)
            // Re-connect to the new location if a tunnel is already up.
            if (state.value is VpnState.Connected || state.value is VpnState.Connecting) {
                SiparVpnService.connect(getApplication(), id)
            }
        }
    }

    fun setAutoConnect(v: Boolean) = viewModelScope.launch { repo.setAutoConnect(v) }
    fun setKillSwitch(v: Boolean) = viewModelScope.launch { repo.setKillSwitch(v) }
    fun setDnsLeakProtection(v: Boolean) = viewModelScope.launch { repo.setDnsLeakProtection(v) }
    fun setProtocol(v: Protocol) = viewModelScope.launch { repo.setProtocol(v) }
    fun setTheme(v: ThemeMode) = viewModelScope.launch { repo.setTheme(v) }
}
