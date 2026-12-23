package tj.sipar.vpn.ui.update

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tj.sipar.vpn.R
import tj.sipar.vpn.api.Announcement

/** A message from the admin panel, shown once. With a button, "OK" becomes the secondary action. */
@Composable
fun AnnouncementDialog(news: Announcement, onButton: () -> Unit, onClose: () -> Unit) {
    val hasButton = news.buttonText.isNotBlank() && news.buttonUrl.isNotBlank()
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(Icons.Rounded.Campaign, null) },
        title = { Text(news.title) },
        text = if (news.body.isNotBlank()) { { Text(news.body) } } else null,
        confirmButton = {
            if (hasButton) Button(onClick = onButton) { Text(news.buttonText) }
            else TextButton(onClick = onClose) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = if (hasButton) { { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } } } else null,
    )
}
