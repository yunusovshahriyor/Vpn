package tj.sipar.vpn.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tj.sipar.vpn.data.Server

sealed interface VpnState {
    data object Disconnected : VpnState
    data class Connecting(val server: Server) : VpnState
    data class Connected(val server: Server, val sinceMillis: Long, val virtualIp: String) : VpnState
    data object Disconnecting : VpnState
    data class Failed(val message: String) : VpnState
}

data class Traffic(
    val downBytesPerSec: Long = 0,
    val upBytesPerSec: Long = 0,
    val totalDown: Long = 0,
    val totalUp: Long = 0,
)

/** Process-wide connection state shared by the service and the UI. */
object VpnController {
    private val _state = MutableStateFlow<VpnState>(VpnState.Disconnected)
    val state: StateFlow<VpnState> = _state.asStateFlow()

    private val _traffic = MutableStateFlow(Traffic())
    val traffic: StateFlow<Traffic> = _traffic.asStateFlow()

    internal fun update(state: VpnState) { _state.value = state }
    internal fun updateTraffic(t: Traffic) { _traffic.value = t }
}
