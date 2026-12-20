package tj.sipar.vpn.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.data.ServerRepository
import tj.sipar.vpn.ui.components.SectionHeader
import tj.sipar.vpn.ui.components.ServerRow

private enum class Filter { ALL, FREE, PREMIUM }

@Composable
fun ServersScreen(
    servers: List<Server>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }

    val visible = servers
        .filter { filter == Filter.ALL || (filter == Filter.PREMIUM) == it.premium }
        .filter { query.isBlank() || it.country.contains(query, true) || it.city.contains(query, true) }
        .sortedBy { it.pingMs }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(stringResource(R.string.locations), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))
        }
        item {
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
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == Filter.ALL, { filter = Filter.ALL }, { Text(stringResource(R.string.filter_all)) })
                FilterChip(filter == Filter.FREE, { filter = Filter.FREE }, { Text(stringResource(R.string.filter_free)) })
                FilterChip(filter == Filter.PREMIUM, { filter = Filter.PREMIUM }, { Text(stringResource(R.string.filter_premium)) })
            }
        }
        if (query.isBlank()) {
            item { SectionHeader(stringResource(R.string.smart_location)) }
            item {
                val fastest = ServerRepository.fastest
                ServerRow(
                    server = fastest,
                    title = stringResource(R.string.fastest_location),
                    subtitle = "${fastest.country} · ${fastest.city}",
                    selected = selectedId == ServerRepository.FASTEST_ID,
                    onClick = { onSelect(ServerRepository.FASTEST_ID) },
                )
            }
        }
        item {
            Row {
                SectionHeader(stringResource(R.string.all_locations))
                Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp))
            }
        }
        items(visible, key = { it.id }) { s ->
            ServerRow(server = s, selected = s.id == selectedId, onClick = { onSelect(s.id) })
        }
    }
}
