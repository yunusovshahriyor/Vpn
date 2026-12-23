package tj.sipar.vpn.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VpnState {
    data object Disconnected : VpnState
    data class Connecting(val serverName: String) : VpnState
    data class Connected(val serverName: String, val sinceMillis: Long) : VpnState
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

    /** Wall-clock time a free session ends, while one runs; null otherwise. */
    private val _freeEndsAt = MutableStateFlow<Long?>(null)
    val freeEndsAt: StateFlow<Long?> = _freeEndsAt.asStateFlow()

    /** The last connection was ended by the free plan's 1-hour limit (until the next connect). */
    private val _freeLimitHit = MutableStateFlow(false)
    val freeLimitHit: StateFlow<Boolean> = _freeLimitHit.asStateFlow()

    internal fun setFreeEndsAt(t: Long?) { _freeEndsAt.value = t }

    /** A rewarded ad was watched: push the running free session's end out (up to the cap). */
    fun extendFree(): Boolean {
        val end = _freeEndsAt.value ?: return false
        val now = System.currentTimeMillis()
        _freeEndsAt.value = minOf(end + tj.sipar.vpn.data.FreePlan.BONUS_MS, now + tj.sipar.vpn.data.FreePlan.MAX_AHEAD_MS)
        return true
    }
    internal fun setFreeLimitHit(v: Boolean) { _freeLimitHit.value = v }

    internal fun update(state: VpnState) { _state.value = state }
    internal fun updateTraffic(t: Traffic) { _traffic.value = t }
}
