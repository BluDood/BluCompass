package com.bludood.blucompass.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The rotating compass rose. [headingDegrees] may be a continuous (unwrapped)
 * angle — the dial simply rotates by it, which is what keeps the animation
 * from spinning the long way round when crossing north.
 */
@Composable
fun CompassDial(headingDegrees: Float, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()

    val minorTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val majorTickColor = MaterialTheme.colorScheme.onSurface
    val northColor = MaterialTheme.colorScheme.error
    val indexColor = MaterialTheme.colorScheme.primary

    val cardinalStyle = TextStyle(
        color = majorTickColor,
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val intercardinalStyle = cardinalStyle.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
    val degreeStyle = TextStyle(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
    )

    Canvas(modifier.aspectRatio(1f)) {
        val radius = size.minDimension / 2f

        rotate(-headingDegrees) {
            drawTicks(radius, minorTickColor, majorTickColor, northColor)
            drawLabels(
                textMeasurer, radius,
                cardinalStyle, intercardinalStyle, degreeStyle, northColor,
            )
        }

        drawIndexMarker(radius, indexColor)
    }
}

private fun DrawScope.drawTicks(
    radius: Float,
    minorColor: androidx.compose.ui.graphics.Color,
    majorColor: androidx.compose.ui.graphics.Color,
    northColor: androidx.compose.ui.graphics.Color,
) {
    val outer = radius * 0.97f
    for (deg in 0 until 360 step 2) {
        val isMajor = deg % 30 == 0
        val angle = Math.toRadians(deg - 90.0)
        val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val inner = outer - if (isMajor) radius * 0.10f else radius * 0.055f
        drawLine(
            color = when {
                deg == 0 -> northColor
                isMajor -> majorColor
                else -> minorColor
            },
            start = center + direction * inner,
            end = center + direction * outer,
            strokeWidth = if (isMajor) 2.5.dp.toPx() else 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawLabels(
    textMeasurer: TextMeasurer,
    radius: Float,
    cardinalStyle: TextStyle,
    intercardinalStyle: TextStyle,
    degreeStyle: TextStyle,
    northColor: androidx.compose.ui.graphics.Color,
) {
    // Degree numbers just inside the ticks.
    for (deg in 0 until 360 step 30) {
        rotate(deg.toFloat()) {
            val layout = textMeasurer.measure(deg.toString(), degreeStyle)
            drawText(
                layout,
                topLeft = Offset(center.x - layout.size.width / 2f, center.y - radius * 0.84f),
            )
        }
    }

    // Cardinal and intercardinal letters further in, oriented radially.
    val labels = listOf(
        0 to "N", 45 to "NE", 90 to "E", 135 to "SE",
        180 to "S", 225 to "SW", 270 to "W", 315 to "NW",
    )
    for ((deg, label) in labels) {
        val cardinal = deg % 90 == 0
        val style = when {
            deg == 0 -> cardinalStyle.copy(color = northColor)
            cardinal -> cardinalStyle
            else -> intercardinalStyle
        }
        rotate(deg.toFloat()) {
            val layout = textMeasurer.measure(label, style)
            drawText(
                layout,
                topLeft = Offset(center.x - layout.size.width / 2f, center.y - radius * 0.72f),
            )
        }
    }
}

/** Fixed notch at the top of the dial marking the current heading. */
private fun DrawScope.drawIndexMarker(radius: Float, color: androidx.compose.ui.graphics.Color) {
    val width = radius * 0.09f
    val height = radius * 0.09f
    val top = center.y - radius
    val path = Path().apply {
        moveTo(center.x - width / 2f, top)
        lineTo(center.x + width / 2f, top)
        lineTo(center.x, top + height)
        close()
    }
    drawPath(path, color)
}
