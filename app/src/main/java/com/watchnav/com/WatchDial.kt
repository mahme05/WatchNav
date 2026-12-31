package com.watchnav.com

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watchnav.com.ui.theme.Navy
import com.watchnav.com.ui.theme.NightCase
import com.watchnav.com.ui.theme.RouteGreen

/**
 * The watch from the logo, showing the current direction at a glance.
 * Hidden from screen readers: the text below it carries the instruction.
 */
@Composable
fun WatchDial(direction: NavDirection?, isLit: Boolean, idleIcon: ImageVector, modifier: Modifier = Modifier) {
    val case = if (isSystemInDarkTheme()) NightCase else Navy
    val ring = if (isLit) Color.White else Color.White.copy(alpha = 0.3f)

    Box(
        modifier = modifier.size(width = 288.dp, height = 316.dp).clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = 132.dp.toPx()
            val strap = Size(152.dp.toPx(), size.height)
            drawRoundRect(case, Offset(center.x - strap.width / 2, 0f), strap, CornerRadius(26.dp.toPx()))
            val crown = Size(24.dp.toPx(), 58.dp.toPx())
            drawRoundRect(
                case, Offset(center.x + radius - 12.dp.toPx(), center.y - crown.height / 2 - 8.dp.toPx()),
                crown, CornerRadius(9.dp.toPx())
            )
            drawCircle(case, radius)
            drawCircle(Navy, radius - 17.dp.toPx())
            drawCircle(ring, radius - 17.dp.toPx(), style = Stroke(7.dp.toPx()))
        }

        Crossfade(targetState = direction, label = "dial") { shown ->
            Column(
                modifier = Modifier.size(width = 176.dp, height = 190.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (shown == null) {
                    Icon(idleIcon, null, Modifier.size(72.dp), tint = ring)
                } else {
                    Icon(maneuverIcon(shown), null, Modifier.size(84.dp), tint = RouteGreen)
                    if (shown.distance.isNotBlank()) {
                        Text(
                            shown.distance, style = MaterialTheme.typography.displaySmall, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (shown.street.isNotBlank()) {
                        Text(
                            shown.street, style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center,
                            maxLines = if (shown.distance.isBlank()) 2 else 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 150.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Falls back to a neutral pointer when the side is unknown, rather than guessing one. */
internal fun maneuverIcon(direction: NavDirection): ImageVector = when (direction.action) {
    "Left" -> Icons.Filled.TurnLeft
    "Right" -> Icons.Filled.TurnRight
    "Slight Left" -> Icons.Filled.TurnSlightLeft
    "Slight Right" -> Icons.Filled.TurnSlightRight
    "Sharp Left" -> Icons.Filled.TurnSharpLeft
    "Sharp Right" -> Icons.Filled.TurnSharpRight
    else -> if (STRAIGHT.containsMatchIn(direction.instruction)) Icons.Filled.Straight else Icons.Filled.Navigation
}

private val STRAIGHT = Regex("""^(?:continue|go straight)\b""", RegexOption.IGNORE_CASE)
