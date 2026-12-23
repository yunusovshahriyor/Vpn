package tj.sipar.vpn.ui.update

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import tj.sipar.vpn.R
import tj.sipar.vpn.api.AppUpdate

/**
 * "A new version is available". [required]: this version is no longer supported, so there is no
 * "Later" and the dialog cannot be dismissed.
 */
@Composable
fun UpdateDialog(update: AppUpdate, required: Boolean, onUpdate: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!required) onLater() },
        properties = DialogProperties(dismissOnBackPress = !required, dismissOnClickOutside = !required),
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = {
            Text(
                if (required) stringResource(R.string.update_required_title)
                else stringResource(R.string.update_title, update.name.ifBlank { "#${update.code}" })
            )
        },
        text = {
            Text(
                update.notes.ifBlank {
                    stringResource(if (required) R.string.update_required_text else R.string.update_default_notes)
                }
            )
        },
        confirmButton = { Button(onClick = onUpdate) { Text(stringResource(R.string.update_now)) } },
        dismissButton = if (required) null else {
            { TextButton(onClick = onLater) { Text(stringResource(R.string.later)) } }
        },
    )
}
