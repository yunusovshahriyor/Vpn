package tj.sipar.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.ui.theme.LocalStatusColors

enum class PowerState { OFF, CONNECTING, ON }

/**
 * Hero control of the home screen: a large circular button surrounded by
 * soft "radar" rings. Rings pulse while connected, a sweeping arc spins
 * while connecting.
 */
@Composable
fun PowerButton(
    state: PowerState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    contentDescription: String? = null,
) {
    val status = LocalStatusColors.current
    val accent by animateColorAsState(
        when (state) {
            PowerState.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
            PowerState.CONNECTING -> status.connecting
            PowerState.ON -> status.protected
        },
        animationSpec = tween(500), label = "accent",
    )
    val transition = rememberInfiniteTransition(label = "power")
    val pulse by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "pulse",
    )
    val sweep by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sweep",
    )
    val breathe by transition.animateFloat(
        0.92f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    )

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        // Expanding rings
        Canvas(Modifier.fillMaxSize()) {
            val base = this.size.minDimension / 2f * 0.62f
            if (state == PowerState.ON) {
                repeat(3) { i ->
                    val p = (pulse + i / 3f) % 1f
                    drawCircle(
                        color = accent.copy(alpha = (1f - p) * 0.35f),
                        radius = base + (this.size.minDimension / 2f - base) * p,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            } else {
                drawCircle(accent.copy(alpha = 0.10f), radius = this.size.minDimension / 2f * 0.92f, style = Stroke(1.dp.toPx()))
                drawCircle(accent.copy(alpha = 0.16f), radius = this.size.minDimension / 2f * 0.78f, style = Stroke(1.dp.toPx()))
            }
        }
        // Spinning arc while connecting
        if (state == PowerState.CONNECTING) {
            Canvas(Modifier.size(size * 0.74f).rotate(sweep)) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, accent)),
                    startAngle = 0f, sweepAngle = 270f, useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        // The button itself
        val scale = if (state == PowerState.ON) breathe else 1f
        val surface = MaterialTheme.colorScheme.surfaceContainerHigh
        Box(
            Modifier
                .size(size * 0.58f * scale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (state == PowerState.OFF) 0.10f else 0.35f), surface)
                    )
                )
                .border(2.dp, accent.copy(alpha = 0.8f), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = androidx.compose.material3.ripple(color = accent),
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.PowerSettingsNew,
                contentDescription = contentDescription,
                tint = accent,
                modifier = Modifier.size(size * 0.22f),
            )
        }
    }
}
