package tj.sipar.vpn.ui.premium

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tj.sipar.vpn.R

/** Shown when a free user taps the Quick Settings tile: that tile is a Premium feature. */
@Composable
fun TilePromoDialog(onBuy: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.ToggleOn, null) },
        title = { Text(stringResource(R.string.tile_promo_title)) },
        text = { Text(stringResource(R.string.tile_promo_text)) },
        confirmButton = { TextButton(onClick = onBuy) { Text(stringResource(R.string.buy_premium)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.later)) } },
    )
}
