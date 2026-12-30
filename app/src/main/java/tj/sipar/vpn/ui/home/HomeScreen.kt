package tj.sipar.vpn.ui.home

import android.Manifest
import android.app.Activity
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import tj.sipar.vpn.R
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.ui.components.PowerButton
import tj.sipar.vpn.ui.components.PowerState
import tj.sipar.vpn.ui.components.SectionHeader
import tj.sipar.vpn.ui.components.ServerRow
import tj.sipar.vpn.ui.components.StatTile
import tj.sipar.vpn.ui.components.formatDuration
import tj.sipar.vpn.ui.components.formatSpeed
import tj.sipar.vpn.ui.theme.LocalStatusColors
import tj.sipar.vpn.vpn.Traffic
import tj.sipar.vpn.vpn.VpnState

@Composable
fun HomeScreen(
    state: VpnState,
    traffic: Traffic,
    server: Server?,
    isFastest: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenServers: () -> Unit,
    modifier: Modifier = Modifier,
    /** false: one built-in location, so the place is not shown anywhere. */
    showLocation: Boolean = true,
    /** Shown instead of "Add a server" when there is no server and none can be added here. */
    noServerHint: String? = null,
    /** Ad slot under the speed tiles (free users). */
    banner: (@Composable () -> Unit)? = null,
    /** Free plan: when the running connection ends (wall-clock millis). */
    freeEndsAt: Long? = null,
    /** The last connection was ended by the free plan's 1-hour limit. */
    freeLimitHit: Boolean = false,
    /** "+1 hour for an ad"; null hides the button (no rewarded unit configured). */
    onWatchAd: (() -> Unit)? = null,
    adLoading: Boolean = false,
    /** Shown under a failed connection; null hides it. */
    onSupport: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val status = LocalStatusColors.current

    // 1) Android must grant VPN consent once; 2) Android 13+ needs notification permission.
    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onConnect()
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun startConnect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val consent = VpnService.prepare(context)
        if (consent != null) vpnPermission.launch(consent) else onConnect()
    }

    // Google Play: the VPN disclosure is accepted once, before Android's own VPN consent.
    var showDisclosure by remember { mutableStateOf(false) }
    fun requestConnect() {
        if (VpnDisclosure.accepted(context)) startConnect() else showDisclosure = true
    }
    if (showDisclosure) {
        VpnDisclosureDialog(
            onAccept = { VpnDisclosure.accept(context); showDisclosure = false; startConnect() },
            onCancel = { showDisclosure = false },
        )
    }

    val power = when (state) {
        is VpnState.Connected -> PowerState.ON
        is VpnState.Connecting, VpnState.Disconnecting -> PowerState.CONNECTING
        else -> PowerState.OFF
    }
    val (label, color) = when (state) {
        is VpnState.Connected -> stringResource(R.string.status_protected) to status.protected
        is VpnState.Connecting -> stringResource(R.string.status_connecting) to status.connecting
        VpnState.Disconnecting -> stringResource(R.string.status_disconnecting) to status.connecting
        is VpnState.Failed -> stringResource(R.string.status_failed) to status.unprotected
        VpnState.Disconnected -> stringResource(R.string.status_unprotected) to status.unprotected
    }

    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0.10f),
                    0.55f to MaterialTheme.colorScheme.background,
                )
            )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ---- Top bar
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                        .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary))),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            }

            Spacer(Modifier.height(28.dp))

            // ---- Headline + timer
            AnimatedContent(targetState = label, label = "headline") { text ->
                Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.height(6.dp))
            val sub = when (state) {
                is VpnState.Connected -> null
                is VpnState.Failed -> state.message
                is VpnState.Connecting -> if (showLocation) stringResource(R.string.securing_tunnel, state.serverName) else null
                else -> if (server != null && freeLimitHit && state is VpnState.Disconnected) stringResource(R.string.free_hour_over)
                    else if (server == null && noServerHint != null) noServerHint
                    else stringResource(if (server == null) R.string.add_server_first else R.string.tap_to_connect)
            }
            if (state is VpnState.Connected) {
                ConnectionTimer(state.sinceMillis)
                if (freeEndsAt != null) {
                    Spacer(Modifier.height(8.dp))
                    FreeCountdown(freeEndsAt, onWatchAd, adLoading)
                }
            } else {
                Text(
                    sub ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                if (state is VpnState.Failed && onSupport != null) {
                    androidx.compose.material3.TextButton(onClick = onSupport) {
                        Icon(Icons.Rounded.SupportAgent, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.support_failed))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            PowerButton(
                state = power,
                onClick = {
                    when {
                        power != PowerState.OFF -> onDisconnect()
                        server == null -> onOpenServers()
                        else -> requestConnect()
                    }
                },
                contentDescription = stringResource(if (power == PowerState.OFF) R.string.action_connect else R.string.action_disconnect),
            )

            if (state is VpnState.Connected && showLocation) {
                Text(
                    stringResource(R.string.connected_via, state.serverName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(16.dp))
            }

            Spacer(Modifier.height(20.dp))

            // ---- Traffic
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(Icons.Rounded.ArrowDownward, stringResource(R.string.download), formatSpeed(traffic.downBytesPerSec), status.protected, Modifier.weight(1f))
                StatTile(Icons.Rounded.ArrowUpward, stringResource(R.string.upload), formatSpeed(traffic.upBytesPerSec), status.glow, Modifier.weight(1f))
            }

            banner?.let {
                Spacer(Modifier.height(16.dp))
                it()
            }

            // ---- Location
            if (showLocation) {
                SectionHeader(stringResource(R.string.current_location), Modifier.fillMaxWidth())
                if (server == null) {
                    Button(onClick = onOpenServers, modifier = Modifier.fillMaxWidth().height(56.dp), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.add_server))
                    }
                } else {
                    ServerRow(
                        server = server,
                        onClick = onOpenServers,
                        title = if (isFastest) stringResource(R.string.fastest_location) else server.name,
                        subtitle = if (isFastest) server.name else server.subtitle,
                        showChevron = true,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Free plan: time left until the connection is cut, ticking every second. */
@Composable
private fun FreeCountdown(endsAt: Long, onWatchAd: (() -> Unit)?, adLoading: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    val left = ((endsAt - now) / 1000).coerceAtLeast(0)
    val text = String.format(java.util.Locale.US, "%02d:%02d", left / 60, left % 60)
    val c = LocalStatusColors.current.connecting
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Timer, null, tint = c, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.free_left, text), color = c, style = MaterialTheme.typography.labelLarge)
    }
    if (onWatchAd != null && tj.sipar.vpn.data.FreePlan.canExtend(endsAt, now)) {
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.FilledTonalButton(
            onClick = onWatchAd,
            enabled = !adLoading,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp),
        ) {
            if (adLoading) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.ad_loading), style = MaterialTheme.typography.labelLarge)
            } else {
                Icon(Icons.Rounded.PlayCircle, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.watch_ad_hour), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ConnectionTimer(sinceMillis: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sinceMillis) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    Text(
        formatDuration(((now - sinceMillis) / 1000).coerceAtLeast(0)),
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
        color = LocalStatusColors.current.protected,
    )
}
