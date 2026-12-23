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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R
import tj.sipar.vpn.data.AppLanguage
import tj.sipar.vpn.data.AppSettings
import tj.sipar.vpn.data.ThemeMode
import tj.sipar.vpn.ui.components.SectionHeader

@Composable
fun SettingsScreen(
    settings: AppSettings,
    versionName: String,
    coreVersion: String,
    onAutoConnect: (Boolean) -> Unit,
    onBypassRu: (Boolean) -> Unit,
    onKillSwitch: () -> Unit,
    onTheme: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
    onAddOwnKey: (() -> Unit)? = null,
    language: String = "",
    onLanguage: ((String) -> Unit)? = null,
    /** Optional Google account: null hides the row, "" = not signed in. */
    googleEmail: String? = null,
    onGoogle: () -> Unit = {},
    /** Name of a newer version announced by the backend; the version row then opens [onUpdate]. */
    updateName: String? = null,
    onUpdate: () -> Unit = {},
    /** "Apps through VPN": null hides the row; [splitLocked] = a Premium feature for this user. */
    onSplit: (() -> Unit)? = null,
    splitLocked: Boolean = false,
    /** "Connect when the phone starts": null hides it; [bootLocked] = a Premium feature for this user. */
    onConnectOnBoot: ((Boolean) -> Unit)? = null,
    bootLocked: Boolean = false,
    /** "Support": null hides it (no support link set in the admin panel). */
    onSupport: (() -> Unit)? = null,
) {
    var themeDialog by rememberSaveable { mutableStateOf(false) }
    var languageDialog by rememberSaveable { mutableStateOf(false) }
    val languageLabels = mapOf("" to stringResource(R.string.language_system)) + AppLanguage.NATIVE_NAMES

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
            if (onConnectOnBoot != null) {
                Divider()
                SwitchItem(
                    Icons.Rounded.PowerSettingsNew, stringResource(R.string.connect_on_boot),
                    stringResource(if (bootLocked) R.string.premium_feature else R.string.connect_on_boot_desc),
                    settings.connectOnBoot && !bootLocked, onConnectOnBoot,
                )
            }
            Divider()
            SwitchItem(Icons.AutoMirrored.Rounded.AltRoute, stringResource(R.string.bypass_ru), stringResource(R.string.bypass_ru_desc), settings.bypassRu, onBypassRu)
            Divider()
            if (onSplit != null) {
                ValueItem(
                    Icons.Rounded.Apps, stringResource(R.string.split_title),
                    if (splitLocked) stringResource(R.string.tab_premium) else when (settings.splitMode) {
                        tj.sipar.vpn.data.SplitMode.ALL -> stringResource(R.string.split_value_all)
                        tj.sipar.vpn.data.SplitMode.ONLY -> stringResource(R.string.split_value_only, settings.splitApps.size)
                        tj.sipar.vpn.data.SplitMode.EXCEPT -> stringResource(R.string.split_value_except, settings.splitApps.size)
                    },
                    onSplit,
                )
                Divider()
            }
            ValueItem(Icons.Rounded.Lock, stringResource(R.string.kill_switch), stringResource(R.string.kill_switch_desc), onKillSwitch)
            if (onAddOwnKey != null) {
                Divider()
                ValueItem(Icons.Rounded.VpnKey, stringResource(R.string.own_key), stringResource(R.string.paste_link), onAddOwnKey)
            }
        }

        if (googleEmail != null) {
            SectionHeader(stringResource(R.string.google_account))
            SettingsGroup {
                if (googleEmail.isBlank()) {
                    ValueItem(Icons.Rounded.AccountCircle, stringResource(R.string.google_sign_in), "", onGoogle)
                } else {
                    ValueItem(Icons.Rounded.AccountCircle, "Google", googleEmail, onClick = null)
                }
            }
        }

        SectionHeader(stringResource(R.string.section_app))
        SettingsGroup {
            if (onLanguage != null) {
                ValueItem(Icons.Rounded.Translate, stringResource(R.string.language), languageLabels[language] ?: languageLabels.getValue("")) { languageDialog = true }
                Divider()
            }
            ValueItem(Icons.Rounded.Palette, stringResource(R.string.theme), themeLabels.getValue(settings.themeMode)) { themeDialog = true }
            Divider()
            if (onSupport != null) {
                ValueItem(Icons.Rounded.SupportAgent, stringResource(R.string.support), stringResource(R.string.support_write), onSupport)
                Divider()
            }
            if (updateName != null) {
                ValueItem(
                    Icons.Rounded.SystemUpdate, stringResource(R.string.version),
                    versionName + " · " + stringResource(R.string.update_available, updateName), onClick = onUpdate,
                )
            } else {
                ValueItem(Icons.Rounded.Info, stringResource(R.string.version), versionName, onClick = null)
            }
            if (coreVersion.isNotBlank()) {
                Divider()
                ValueItem(Icons.Rounded.Memory, stringResource(R.string.core), coreVersion, onClick = null)
            }
        }
        Spacer(Modifier.size(24.dp))
    }

    if (languageDialog && onLanguage != null) {
        ChoiceDialog(
            title = stringResource(R.string.language),
            options = languageLabels,
            selected = language,
            onSelect = { languageDialog = false; if (it != language) onLanguage(it) },
            onDismiss = { languageDialog = false },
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
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 200.dp),
        )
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
