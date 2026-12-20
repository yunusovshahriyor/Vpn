package tj.sipar.vpn.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R
import tj.sipar.vpn.data.AppSettings
import tj.sipar.vpn.data.Protocol
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.ui.components.SectionHeader

@Composable
fun SettingsScreen(
    settings: AppSettings,
    versionName: String,
    onAutoConnect: (Boolean) -> Unit,
    onKillSwitch: (Boolean) -> Unit,
    onDnsLeak: (Boolean) -> Unit,
    onProtocol: (Protocol) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var protocolDialog by rememberSaveable { mutableStateOf(false) }
    var themeDialog by rememberSaveable { mutableStateOf(false) }

    val themeLabels = mapOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
    )

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))

        SectionHeader(stringResource(R.string.section_connection))
        SettingsGroup {
            SwitchItem(Icons.Rounded.Bolt, stringResource(R.string.auto_connect), stringResource(R.string.auto_connect_desc), settings.autoConnect, onAutoConnect)
            Divider()
            SwitchItem(Icons.Rounded.Lock, stringResource(R.string.kill_switch), stringResource(R.string.kill_switch_desc), settings.killSwitch, onKillSwitch)
            Divider()
            ValueItem(Icons.Rounded.SettingsEthernet, stringResource(R.string.protocol), settings.protocol.label) { protocolDialog = true }
        }

        SectionHeader(stringResource(R.string.section_privacy))
        SettingsGroup {
            SwitchItem(Icons.Rounded.Dns, stringResource(R.string.dns_leak), stringResource(R.string.dns_leak_desc), settings.dnsLeakProtection, onDnsLeak)
        }

        SectionHeader(stringResource(R.string.section_app))
        SettingsGroup {
            ValueItem(Icons.Rounded.Palette, stringResource(R.string.theme), themeLabels.getValue(settings.themeMode)) { themeDialog = true }
            Divider()
            ValueItem(Icons.Rounded.Info, stringResource(R.string.version), versionName, onClick = null)
        }
        Spacer(Modifier.size(24.dp))
    }

    if (protocolDialog) {
        ChoiceDialog(
            title = stringResource(R.string.protocol),
            options = Protocol.entries.associateWith { it.label },
            selected = settings.protocol,
            onSelect = { onProtocol(it); protocolDialog = false },
            onDismiss = { protocolDialog = false },
        )
    }
    if (themeDialog) {
        ChoiceDialog(
            title = stringResource(R.string.theme),
            options = themeLabels,
            selected = settings.themeMode,
            onSelect = { onTheme(it); themeDialog = false },
            onDismiss = { themeDialog = false },
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column { content() }
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun ItemIcon(icon: ImageVector) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun SwitchItem(icon: ImageVector, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = checked, role = Role.Switch, onClick = { onChange(!checked) })
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
    }
}

@Composable
private fun ValueItem(icon: ImageVector, title: String, value: String, onClick: (() -> Unit)?) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.selectable(false, role = Role.Button, onClick = onClick) else base)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(icon)
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: Map<T, String>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .selectable(value == selected, role = Role.RadioButton) { onSelect(value) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
