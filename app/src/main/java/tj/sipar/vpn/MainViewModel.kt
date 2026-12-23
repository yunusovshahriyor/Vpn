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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import tj.sipar.vpn.api.Account
import tj.sipar.vpn.api.AccountRepository
import tj.sipar.vpn.api.ApiException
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

sealed interface RedeemResult {
    data object Success : RedeemResult
    /** A friend's invite code was accepted: both got [days] of Premium. */
    data class Invited(val days: Int) : RedeemResult
    data class Error(val message: String) : RedeemResult
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SettingsRepository(app)
    private val accounts = AccountRepository(app)

    /** Built with a backend: servers and plans come from it. */
    val managedMode: Boolean = accounts.enabled

    val state: StateFlow<VpnState> = VpnController.state
    val freeEndsAt: StateFlow<Long?> = VpnController.freeEndsAt
    val freeLimitHit: StateFlow<Boolean> = VpnController.freeLimitHit

    private val _tilePromo = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** A free user tapped the Quick Settings tile; the app explains it is a Premium feature. */
    val tilePromo: StateFlow<Boolean> = _tilePromo
    fun showTilePromo(v: Boolean) { _tilePromo.value = v }


    private val _openPremium = MutableStateFlow(false)
    /** Opened from a reminder: show the Premium tab (then reset). */
    val openPremium: StateFlow<Boolean> = _openPremium
    fun openPremium(v: Boolean) { _openPremium.value = v }

    private val _rewardLoading = MutableStateFlow(false)
    val rewardLoading: StateFlow<Boolean> = _rewardLoading.asStateFlow()

    /** "+1 hour for an ad": shows a rewarded ad and, if it was watched, extends the free session. */
    fun watchAdForHour(activity: androidx.activity.ComponentActivity, onResult: (tj.sipar.vpn.ads.Ads.RewardResult) -> Unit) {
        if (_rewardLoading.value) return
        _rewardLoading.value = true
        viewModelScope.launch {
            val r = try { tj.sipar.vpn.ads.Ads.showRewarded(activity) } finally { _rewardLoading.value = false }
            if (r == tj.sipar.vpn.ads.Ads.RewardResult.REWARDED && VpnController.extendFree()) {
                // The 5-minute warning, if it is up, no longer holds.
                getApplication<Application>().getSystemService(android.app.NotificationManager::class.java)
                    .cancel(SiparVpnService.LIMIT_NOTIF_ID)
            }
            onResult(r)
        }
    }
    val traffic: StateFlow<Traffic> = VpnController.traffic

    val settings: StateFlow<AppSettings> =
        repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val account: StateFlow<Account?> = accounts.account.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val updatePrefs = app.getSharedPreferences("app_update", android.content.Context.MODE_PRIVATE)
    private val _updateSnoozed = MutableStateFlow(updatePrefs.getInt("snoozed_code", 0) to updatePrefs.getLong("snoozed_at", 0L))

    /** The update dialog: shown for a newer version unless "Later" was tapped for it in the last day. */
    val updateOffer: StateFlow<tj.sipar.vpn.api.AppUpdate?> = combine(account, _updateSnoozed) { acc, (code, at) ->
        acc?.update?.takeIf { u ->
            u.isNewerThan(BuildConfig.VERSION_CODE) &&
                (u.isRequiredFor(BuildConfig.VERSION_CODE) || code != u.code || System.currentTimeMillis() - at > 24 * 60 * 60 * 1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val newsPrefs = app.getSharedPreferences("announcements", android.content.Context.MODE_PRIVATE)
    private val _seenNews = MutableStateFlow(newsPrefs.getStringSet("seen", emptySet()).orEmpty())

    /** The oldest announcement not shown yet; each is shown once. Waits while an update dialog is up. */
    val announcement: StateFlow<tj.sipar.vpn.api.Announcement?> =
        combine(account, _seenNews, updateOffer) { acc, seen, update ->
            if (update != null) null
            else acc?.announcements.orEmpty().lastOrNull { it.id.toString() !in seen }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The background check may have shown some as notifications meanwhile. */
    fun reloadSeenNews() {
        _seenNews.value = newsPrefs.getStringSet("seen", emptySet()).orEmpty()
    }

    fun markSeen(id: Long) {
        // Keep only ids the server still sends, so the set does not grow forever.
        val live = account.value?.announcements.orEmpty().map { it.id.toString() }.toSet()
        val next = (_seenNews.value + id.toString()).filterTo(mutableSetOf()) { it in live || it == id.toString() }
        newsPrefs.edit().putStringSet("seen", next).apply()
        _seenNews.value = next
    }

    fun snoozeUpdate(code: Int) {
        val now = System.currentTimeMillis()
        updatePrefs.edit().putInt("snoozed_code", code).putLong("snoozed_at", now).apply()
        _updateSnoozed.value = code to now
    }

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    /** id -> latency in ms; -1 = unreachable. */
    private val pings = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _pinging = MutableStateFlow(false)
    val pinging: StateFlow<Boolean> = _pinging

    val servers: StateFlow<List<Server>> = combine(repo.servers, account, pings) { own, acc, p ->
        val managed = acc?.servers.orEmpty().mapNotNull { Server.fromRemote(it) }
        (managed + own).map { s -> s.copy(pingMs = p[s.id]?.takeIf { it >= 0 }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedServer: StateFlow<Server?> = combine(servers, settings) { list, s -> resolve(list, s.selectedServerId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val xrayVersion: String by lazy { XrayCore.version }

    init {
        viewModelScope.launch {
            if (managedMode) doRefresh()
            val s = repo.settings.first()
            if (s.autoConnect && servers.value.any { !it.locked } && state.value == VpnState.Disconnected &&
                VpnService.prepare(getApplication()) == null
            ) connect()
            pingAll()
        }
    }

    private fun usable(list: List<Server>) = list.filter { !it.locked }

    /** Lowest measured latency among the servers this plan may use; backend servers first. */
    fun fastest(list: List<Server>): Server? {
        val ok = usable(list)
        return ok.filter { it.pingMs != null }.minByOrNull { it.pingMs!! }
            ?: ok.firstOrNull { it.managed } ?: ok.firstOrNull()
    }

    private fun resolve(list: List<Server>, id: String): Server? =
        if (id == FASTEST_ID) fastest(list) else list.firstOrNull { it.id == id && !it.locked } ?: fastest(list)

    /** Re-reads plan and server list from the backend, then re-measures latency. */
    fun refreshAccount() {
        if (!managedMode || _syncing.value) return
        viewModelScope.launch {
            doRefresh()
            pingAll()
        }
    }

    private suspend fun doRefresh() {
        _syncing.value = true
        try {
            accounts.refresh()
            _syncError.value = null
        } catch (e: Exception) {
            _syncError.value = e.message ?: e.javaClass.simpleName
        } finally {
            _syncing.value = false
        }
    }

    suspend fun redeem(code: String): RedeemResult = try {
        val acc = accounts.redeem(code.trim())
        pingAll()
        if (acc.redeemedReferralDays > 0) RedeemResult.Invited(acc.redeemedReferralDays) else RedeemResult.Success
    } catch (e: ApiException) {
        RedeemResult.Error(e.message ?: "Error ${e.status}")
    } catch (e: Exception) {
        RedeemResult.Error(e.message ?: e.javaClass.simpleName)
    }

    /** Optional Google account: null when the user closed Google's sheet. */
    suspend fun signInWithGoogle(activity: android.app.Activity): RedeemResult? = try {
        val idToken = tj.sipar.vpn.api.GoogleSignIn.idToken(activity)
        if (idToken == null) null else {
            val wasOn = state.value is tj.sipar.vpn.vpn.VpnState.Connected
            val oldLink = selectedServer.value?.link
            accounts.signInWithGoogle(idToken)
            // Moving to an existing account changes the VPN key: reconnect with the new one.
            if (wasOn) {
                kotlinx.coroutines.withTimeoutOrNull(5_000) { selectedServer.first { it != null && it.link != oldLink } }
                    ?.let { connect() }
            }
            pingAll()
            RedeemResult.Success
        }
    } catch (e: ApiException) {
        RedeemResult.Error(e.message ?: "Error ${e.status}")
    } catch (e: Exception) {
        RedeemResult.Error(e.message ?: e.javaClass.simpleName)
    }

    fun connect() {
        val server = selectedServer.value ?: return
        SiparVpnService.connect(getApplication(), server, settings.value.bypassRu)
    }

    fun disconnect() = SiparVpnService.disconnect(getApplication())

    /** Saves the per-app choice; a running tunnel is rebuilt at once so it takes effect. */
    fun setSplit(mode: tj.sipar.vpn.data.SplitMode, apps: Set<String>) = viewModelScope.launch {
        repo.setSplit(mode, apps)
        if (state.value is VpnState.Connected) connect()
    }

    fun selectServer(id: String) {
        viewModelScope.launch {
            repo.setServer(id)
            if (state.value is VpnState.Connected || state.value is VpnState.Connecting) {
                resolve(servers.value, id)?.let { SiparVpnService.connect(getApplication(), it, settings.value.bypassRu) }
            }
        }
    }

    /** Imports own keys from pasted text; returns the number of new servers. */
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
            usable(servers.value).map { s ->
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
    fun setConnectOnBoot(v: Boolean) = viewModelScope.launch { repo.setConnectOnBoot(v) }
    fun setTheme(v: ThemeMode) = viewModelScope.launch { repo.setTheme(v) }
}
