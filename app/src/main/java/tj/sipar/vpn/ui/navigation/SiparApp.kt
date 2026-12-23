package tj.sipar.vpn.ui.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.lifecycle.compose.LifecycleResumeEffect
import tj.sipar.vpn.ui.premium.PremiumScreen
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import tj.sipar.vpn.MainViewModel
import tj.sipar.vpn.RedeemResult
import tj.sipar.vpn.R
import tj.sipar.vpn.data.FASTEST_ID
import tj.sipar.vpn.ui.home.HomeScreen
import tj.sipar.vpn.ui.servers.ServersScreen
import tj.sipar.vpn.ui.settings.SettingsScreen

private const val APPS_ROUTE = "apps"

private enum class Tab(val route: String, val icon: ImageVector, val label: Int) {
    HOME("home", Icons.Rounded.Shield, R.string.tab_home),
    SERVERS("servers", Icons.Rounded.Public, R.string.tab_servers),
    PREMIUM("premium", Icons.Rounded.WorkspacePremium, R.string.tab_premium),
    SETTINGS("settings", Icons.Rounded.Settings, R.string.tab_settings),
}

@Composable
fun SiparApp(vm: MainViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    val state by vm.state.collectAsStateWithLifecycle()
    val traffic by vm.traffic.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val server by vm.selectedServer.collectAsStateWithLifecycle()
    val servers by vm.servers.collectAsStateWithLifecycle()
    val pinging by vm.pinging.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val freeEndsAt by vm.freeEndsAt.collectAsStateWithLifecycle()
    val freeLimitHit by vm.freeLimitHit.collectAsStateWithLifecycle()
    val tilePromo by vm.tilePromo.collectAsStateWithLifecycle()
    val rewardLoading by vm.rewardLoading.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val syncError by vm.syncError.collectAsStateWithLifecycle()
    // With our own servers there is a single location: no Locations tab.
    // Without a backend the tab stays, since that is where keys are pasted.
    val tabs = Tab.entries.filter {
        if (vm.managedMode) it != Tab.SERVERS else it != Tab.PREMIUM
    }

    // Refresh plan + servers whenever the app comes back to the foreground.
    LifecycleResumeEffect(Unit) {
        vm.refreshAccount()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val pasteKeys: () -> Unit = {
        val text = clipboard.getText()?.text.orEmpty()
        scope.launch {
            val added = vm.import(text)
            val msg = if (added > 0) context.getString(R.string.servers_added, added)
            else context.getString(R.string.no_links_found)
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val account0 = account
    val googleShown = vm.managedMode && tj.sipar.vpn.api.GoogleSignIn.configured && account0?.googleEnabled == true
    val googleSignIn: suspend () -> RedeemResult? = {
        val activity = context.findActivity()
        val r = if (activity == null) null else vm.signInWithGoogle(activity)
        if (r == RedeemResult.Success) {
            vm.account.value?.email?.takeIf { it.isNotBlank() }?.let {
                Toast.makeText(context, context.getString(R.string.google_signed_in, it), Toast.LENGTH_SHORT).show()
            }
        }
        r
    }

    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = { go(tab.route) },
                        icon = { Icon(tab.icon, null) },
                        label = { Text(stringResource(tab.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding)) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    state = state,
                    traffic = traffic,
                    server = server,
                    isFastest = settings.selectedServerId == FASTEST_ID && servers.size > 1,
                    onConnect = vm::connect,
                    onDisconnect = vm::disconnect,
                    onOpenServers = { if (vm.managedMode) vm.refreshAccount() else go(Tab.SERVERS.route) },
                    showLocation = !vm.managedMode,
                    freeEndsAt = freeEndsAt,
                    freeLimitHit = freeLimitHit,
                    adLoading = rewardLoading,
                    onSupport = account?.supportUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        { openSupport(context, url, account?.userId) }
                    },
                    onWatchAd = if (tj.sipar.vpn.ads.Ads.rewardedEnabled) {
                        {
                            val activity = context.findActivity() as? androidx.activity.ComponentActivity
                            if (activity != null) vm.watchAdForHour(activity) { r ->
                                val msg = when (r) {
                                    tj.sipar.vpn.ads.Ads.RewardResult.REWARDED -> R.string.bonus_added
                                    tj.sipar.vpn.ads.Ads.RewardResult.NOT_REWARDED -> R.string.ad_not_finished
                                    tj.sipar.vpn.ads.Ads.RewardResult.UNAVAILABLE -> R.string.ad_unavailable
                                }
                                Toast.makeText(context, context.getString(msg), Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else null,
                    // Free users only; a new user (no account yet) and the trial count as Premium.
                    banner = if (vm.managedMode && account?.isPremium == false && tj.sipar.vpn.ads.Ads.bannerEnabled) {
                        { tj.sipar.vpn.ads.Ads.Banner(maxHeightDp = 100, onClose = { go(Tab.PREMIUM.route) }) }
                    } else null,
                    noServerHint = when {
                        !vm.managedMode -> null
                        syncError != null -> stringResource(R.string.sync_error, syncError.orEmpty())
                        else -> stringResource(R.string.loading_servers)
                    },
                )
            }
            composable(Tab.SERVERS.route) {
                ServersScreen(
                    servers = servers,
                    fastest = vm.fastest(servers),
                    selectedId = settings.selectedServerId,
                    pinging = pinging,
                    onSelect = { vm.selectServer(it); go(Tab.HOME.route) },
                    onPaste = pasteKeys,
                    onPing = vm::pingAll,
                    onDelete = { vm.removeServer(it) },
                    managedMode = vm.managedMode,
                    syncing = syncing,
                    syncError = syncError,
                    onRetry = vm::refreshAccount,
                    onLockedClick = { go(Tab.PREMIUM.route) },
                )
            }
            composable(Tab.PREMIUM.route) {
                PremiumScreen(
                    account = account,
                    onBuy = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                    onRedeem = vm::redeem,
                    onGoogleSignIn = if (googleShown) googleSignIn else null,
                )
            }
            composable(APPS_ROUTE) {
                var apps by remember { mutableStateOf<List<tj.sipar.vpn.ui.apps.AppEntry>?>(null) }
                LaunchedEffect(Unit) {
                    apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { tj.sipar.vpn.ui.apps.loadApps(context) }
                }
                tj.sipar.vpn.ui.apps.AppsScreen(
                    mode = settings.splitMode, selected = settings.splitApps, apps = apps,
                    onSave = { m, set ->
                        vm.setSplit(m, set)
                        Toast.makeText(context, context.getString(R.string.split_saved), Toast.LENGTH_SHORT).show()
                        nav.popBackStack()
                    },
                    onBack = { nav.popBackStack() },
                )
            }
            composable(Tab.SETTINGS.route) {
                val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                SettingsScreen(
                    settings = settings,
                    versionName = version,
                    coreVersion = vm.xrayVersion,
                    onAutoConnect = { vm.setAutoConnect(it) },
                    onBypassRu = { vm.setBypassRu(it) },
                    onKillSwitch = {
                        // Android enforces the kill switch itself:
                        // "Always-on VPN" + "Block connections without VPN".
                        runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                    },
                    onTheme = { vm.setTheme(it) },
                    onAddOwnKey = if (vm.managedMode) pasteKeys else null,
                    // Per-app VPN is Premium on our servers; with own keys (no backend) it is open.
                    splitLocked = vm.managedMode && account?.isPremium != true,
                    bootLocked = vm.managedMode && account?.isPremium != true,
                    onConnectOnBoot = { on ->
                        when {
                            vm.managedMode && account?.isPremium != true -> go(Tab.PREMIUM.route)
                            // Without the VPN permission (given at the first connection) Android cannot start it at boot.
                            on && android.net.VpnService.prepare(context) != null ->
                                Toast.makeText(context, context.getString(R.string.connect_once_first), Toast.LENGTH_LONG).show()
                            else -> vm.setConnectOnBoot(on)
                        }
                    },
                    onSplit = {
                        if (vm.managedMode && account?.isPremium != true) go(Tab.PREMIUM.route) else nav.navigate(APPS_ROUTE)
                    },
                    language = remember { tj.sipar.vpn.data.AppLanguage.current(context) },
                    onLanguage = { tag -> context.findActivity()?.let { tj.sipar.vpn.data.AppLanguage.set(it, tag) } },
                    googleEmail = if (googleShown) account0?.email.orEmpty() else null,
                    updateName = account?.update?.takeIf { it.isNewerThan(tj.sipar.vpn.BuildConfig.VERSION_CODE) }
                        ?.let { it.name.ifBlank { "#${it.code}" } },
                    onUpdate = { account?.update?.let { openUpdate(context, it.url) } },
                    onSupport = account?.supportUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        { openSupport(context, url, account?.userId) }
                    },
                    onGoogle = {
                        scope.launch {
                            (googleSignIn() as? RedeemResult.Error)?.let {
                                Toast.makeText(context, it.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                )
            }
        }
    }

    val updateOffer by vm.updateOffer.collectAsStateWithLifecycle()
    updateOffer?.let { u ->
        tj.sipar.vpn.ui.update.UpdateDialog(
            update = u,
            required = u.isRequiredFor(tj.sipar.vpn.BuildConfig.VERSION_CODE),
            onUpdate = { openUpdate(context, u.url) },
            onLater = { vm.snoozeUpdate(u.code) },
        )
    }

    val announcement by vm.announcement.collectAsStateWithLifecycle()
    announcement?.let { n ->
        tj.sipar.vpn.ui.update.AnnouncementDialog(
            news = n,
            onButton = { vm.markSeen(n.id); openUpdate(context, n.buttonUrl) },
            onClose = { vm.markSeen(n.id) },
        )
    }

    val openPremium by vm.openPremium.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(openPremium) {
        if (openPremium) {
            vm.openPremium(false)
            if (vm.managedMode) go(Tab.PREMIUM.route)
        }
    }

    if (tilePromo) {
        tj.sipar.vpn.ui.premium.TilePromoDialog(
            onBuy = { vm.showTilePromo(false); go(Tab.PREMIUM.route) },
            onDismiss = { vm.showTilePromo(false) },
        )
    }
}

/**
 * Opens the support chat. The user's ID, app version and phone are copied first, so the first
 * message already says who is writing (paste is one tap in Telegram).
 */
private fun openSupport(context: android.content.Context, url: String, userId: Long?) {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    val info = buildString {
        append("Sipar VPN")
        if (userId != null) append(" · ID #").append(userId)
        append(" · v").append(version)
        append(" · Android ").append(android.os.Build.VERSION.RELEASE)
        append(" · ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
    }
    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Sipar VPN", info))
    Toast.makeText(context, context.getString(R.string.support_copied), Toast.LENGTH_LONG).show()
    openUpdate(context, url)
}

/** The download page or APK opens in the browser (or Telegram), which handles the download. */
private fun openUpdate(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
