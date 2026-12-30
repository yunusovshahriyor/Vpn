package tj.sipar.vpn.ui.home

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R

/**
 * Google Play's VpnService policy: a prominent in-app disclosure, accepted by the user, before
 * the app first asks Android for VPN consent. Shown once; "Cancel" leaves the VPN off.
 */
object VpnDisclosure {
    const val PRIVACY_URL = "https://yunusovshahriyor.github.io/Vpn/privacy/"
    private const val PREFS = "vpn_disclosure"
    private const val KEY = "accepted_v1"

    fun accepted(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun accept(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply()
}

@Composable
fun VpnDisclosureDialog(onAccept: () -> Unit, onCancel: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Rounded.Shield, null) },
        title = { Text(stringResource(R.string.disclosure_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.disclosure_body))
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { runCatching { uri.openUri(VpnDisclosure.PRIVACY_URL) } }) {
                    Text(stringResource(R.string.disclosure_privacy), style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        confirmButton = { Button(onClick = onAccept) { Text(stringResource(R.string.disclosure_accept)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.disclosure_cancel)) } },
    )
}
