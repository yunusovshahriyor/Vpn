package tj.sipar.vpn.ui.navigation

import android.content.Intent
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
import tj.sipar.vpn.R
import tj.sipar.vpn.data.FASTEST_ID
import tj.sipar.vpn.ui.home.HomeScreen
import tj.sipar.vpn.ui.servers.ServersScreen
import tj.sipar.vpn.ui.settings.SettingsScreen

private enum class Tab(val route: String, val icon: ImageVector, val label: Int) {
    HOME("home", Icons.Rounded.Shield, R.string.tab_home),
    SERVERS("servers", Icons.Rounded.Public, R.string.tab_servers),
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
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Tab.entries.forEach { tab ->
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
                    onOpenServers = { go(Tab.SERVERS.route) },
                )
            }
            composable(Tab.SERVERS.route) {
                ServersScreen(
                    servers = servers,
                    fastest = vm.fastest(servers),
                    selectedId = settings.selectedServerId,
                    pinging = pinging,
                    onSelect = { vm.selectServer(it); go(Tab.HOME.route) },
                    onPaste = {
                        val text = clipboard.getText()?.text.orEmpty()
                        scope.launch {
                            val added = vm.import(text)
                            val msg = if (added > 0) context.getString(R.string.servers_added, added)
                            else context.getString(R.string.no_links_found)
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onPing = vm::pingAll,
                    onDelete = { vm.removeServer(it) },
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
                )
            }
        }
    }
}
