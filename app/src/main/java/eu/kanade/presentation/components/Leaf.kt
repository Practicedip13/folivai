package eu.kanade.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * @param fill how much of the goal of the day was read, from 0 to 1, or null for a day still to come.
 */
@Immutable
data class BranchDay(
    val label: String,
    val description: String,
    val fill: Float?,
    val isToday: Boolean,
)

/** Days as leaves on a branch, each one as full as what was read that day. */
@Composable
fun ReadingBranch(
    days: List<BranchDay>,
    modifier: Modifier = Modifier,
) {
    val stemColor = MaterialTheme.colorScheme.outline
    val leafColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.outlineVariant
    val fullColor = MaterialTheme.colorScheme.tertiary

    Column(modifier = modifier.clearAndSetSemantics { contentDescription = days.joinToString { it.description } }) {
        Canvas(modifier = Modifier.fillMaxWidth().height(84.dp)) {
            val step = size.width / days.size
            fun stemAt(x: Float) = size.height / 2 + sin(x / size.width * 5.2f) * 6.dp.toPx()

            val stem = Path().apply {
                moveTo(0f, stemAt(0f))
                var x = 0f
                while (x < size.width) {
                    x = (x + 8.dp.toPx()).coerceAtMost(size.width)
                    lineTo(x, stemAt(x))
                }
            }
            drawPath(stem, stemColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

            days.forEachIndexed { index, day ->
                val x = (index + 0.5f) * step
                val base = Offset(x, stemAt(x))
                if (day.fill == null) {
                    drawCircle(emptyColor, radius = 3.dp.toPx(), center = base)
                } else {
                    val isAbove = index % 2 == 0
                    rotate(degrees = if (isAbove) 24f else 156f, pivot = base) {
                        drawLeaf(
                            base = base,
                            leafSize = Size(20.dp.toPx(), 36.dp.toPx()),
                            fill = day.fill,
                            color = if (day.fill >= 1f) fullColor else leafColor,
                            emptyColor = if (day.isToday) leafColor else emptyColor,
                        )
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            days.forEach { day ->
                Text(
                    text = day.label,
                    modifier = Modifier.weight(1f),
                    color = if (day.isToday) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (day.isToday) FontWeight.Bold else null,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Draws a leaf that grows up from [base] and is filled up to [fill] of its length. */
private fun DrawScope.drawLeaf(base: Offset, leafSize: Size, fill: Float, color: Color, emptyColor: Color) {
    val leaf = leafPath(leafSize)
    translate(left = base.x - leafSize.width / 2, top = base.y - leafSize.height) {
        if (fill > 0) {
            // A little reading has to be visible too
            val filled = leafSize.height * fill.coerceIn(0.15f, 1f)
            clipRect(left = 0f, top = leafSize.height - filled, right = leafSize.width, bottom = leafSize.height) {
                drawPath(leaf, color)
            }
        }
        drawPath(leaf, if (fill > 0) color else emptyColor, style = Stroke(width = 1.5.dp.toPx()))
    }
}

private fun leafPath(size: Size): Path = Path().apply {
    moveTo(size.width / 2, 0f)
    cubicTo(size.width * 1.08f, size.height * 0.30f, size.width, size.height * 0.80f, size.width / 2, size.height)
    cubicTo(0f, size.height * 0.80f, size.width * -0.08f, size.height * 0.30f, size.width / 2, 0f)
    close()
}
