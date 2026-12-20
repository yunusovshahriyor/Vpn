package tj.sipar.vpn.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R
import tj.sipar.vpn.data.FASTEST_ID
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.ui.components.SectionHeader
import tj.sipar.vpn.ui.components.ServerRow

@Composable
fun ServersScreen(
    servers: List<Server>,
    fastest: Server?,
    selectedId: String,
    pinging: Boolean,
    onSelect: (String) -> Unit,
    onPaste: () -> Unit,
    onPing: () -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
    managedMode: Boolean = false,
    syncing: Boolean = false,
    syncError: String? = null,
    onRetry: () -> Unit = {},
    onLockedClick: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Server?>(null) }

    val visible = servers
        .filter { query.isBlank() || it.name.contains(query, true) || it.profile.host.contains(query, true) }
        .sortedWith(compareBy<Server> { it.locked }.thenBy { it.pingMs ?: Int.MAX_VALUE })
    val usableCount = servers.count { !it.locked }

    @Composable
    fun ServerItem(s: Server) = ServerRow(
        server = s,
        selected = !s.locked && (s.id == selectedId || (usableCount == 1 && selectedId == FASTEST_ID)),
        onClick = { if (s.locked) onLockedClick() else onSelect(s.id) },
        onLongClick = if (s.managed) null else ({ toDelete = s }),
    )

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.locations), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                if (servers.isNotEmpty() || managedMode) {
                    FilledTonalIconButton(onClick = { if (managedMode) onRetry() else onPing() }, enabled = !pinging && !syncing) {
                        if (pinging || syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, stringResource(R.string.test_ping))
                    }
                }
                if (!managedMode) {
                    FilledTonalIconButton(onClick = onPaste) {
                        Icon(Icons.Rounded.ContentPaste, stringResource(R.string.paste_link))
                    }
                }
            }
        }

        if (syncError != null && managedMode) {
            item {
                Text(
                    stringResource(R.string.sync_error, syncError),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (servers.isEmpty()) {
            if (managedMode) {
                item {
                    Text(
                        stringResource(if (syncing) R.string.loading_servers else R.string.no_servers_managed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                item { EmptyState(onPaste) }
            }
            return@LazyColumn
        }

        if (servers.size > 5) item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        if (query.isBlank() && fastest != null && usableCount > 1) {
            item { SectionHeader(stringResource(R.string.smart_location)) }
            item {
                ServerRow(
                    server = fastest,
                    title = stringResource(R.string.fastest_location),
                    subtitle = fastest.name,
                    selected = selectedId == FASTEST_ID,
                    onClick = { onSelect(FASTEST_ID) },
                )
            }
        }

        val free = visible.filter { it.managed && !it.premium }
        val premium = visible.filter { it.managed && it.premium }
        val own = visible.filter { !it.managed }
        if (free.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.section_free)) }
            items(free, key = { it.id }) { ServerItem(it) }
        }
        if (premium.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.section_premium)) }
            items(premium, key = { it.id }) { ServerItem(it) }
        }
        if (own.isNotEmpty()) {
            item { SectionHeader(stringResource(if (managedMode) R.string.section_own else R.string.all_locations)) }
            items(own, key = { it.id }) { ServerItem(it) }
            item {
                Text(
                    stringResource(R.string.long_press_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_server_title)) },
            text = { Text("${s.flag} ${s.name}") },
            confirmButton = { TextButton(onClick = { onDelete(s.id); toDelete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun EmptyState(onPaste: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp, start = 12.dp, end = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.VpnKey, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.no_servers_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.no_servers_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPaste) {
            Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.paste_link))
        }
    }
}
