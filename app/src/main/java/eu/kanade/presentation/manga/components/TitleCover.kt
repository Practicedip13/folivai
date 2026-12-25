package eu.kanade.presentation.manga.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Eco
import kotlin.math.floor

/** A cover for a title that has no picture, or whose picture can't be loaded. It has the same colour every time. */
@Composable
fun TitleCover(title: String, modifier: Modifier = Modifier) {
    // It stands in for a picture, which doesn't grow with the text size of the system either
    val pictureDensity = Density(LocalDensity.current.density, fontScale = 1f)
    CompositionLocalProvider(LocalDensity provides pictureDensity) {
        ClothCover(title, modifier)
    }
}

@Composable
private fun ClothCover(title: String, modifier: Modifier) {
    val style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.sp)
    val textMeasurer = rememberTextMeasurer()
    val widestWord = remember(title, style, textMeasurer) {
        val largest = style.copy(fontSize = MAX_FONT_SIZE.sp)
        title.split(' ', '-').maxOf { textMeasurer.measure(it, largest, softWrap = false).size.width }
    }
    val cloth = CLOTHS[title.hashCode().mod(CLOTHS.size)]
    BoxWithConstraints(modifier = modifier.background(cloth).clearAndSetSemantics {}) {
        // A word that is wider than the cover would be split anywhere
        val fit = constraints.maxWidth * TITLE_WIDTH / widestWord.coerceAtLeast(1)
        val maxFontSize = floor(MAX_FONT_SIZE * fit).coerceIn(MIN_FONT_SIZE + 1, MAX_FONT_SIZE)
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(0.06f).background(Color.Black.copy(alpha = 0.18f)))
        Column(modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.94f)) {
            Box(modifier = Modifier.weight(1f))
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(TITLE_WIDTH / 0.94f).weight(5f).align(Alignment.CenterHorizontally),
                color = INK,
                autoSize = TextAutoSize.StepBased(MIN_FONT_SIZE.sp, maxFontSize.sp, stepSize = 1.sp),
                overflow = TextOverflow.Ellipsis,
                lineHeight = 1.25.em,
                style = style,
            )
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.Eco,
                contentDescription = null,
                modifier = Modifier.weight(1.2f).align(Alignment.CenterHorizontally),
                tint = INK.copy(alpha = 0.7f),
            )
            Box(modifier = Modifier.weight(0.6f))
        }
    }
}

/** Of the cover, of which the spine takes 6 percent. */
private const val TITLE_WIDTH = 0.8f

private const val MIN_FONT_SIZE = 5f
private const val MAX_FONT_SIZE = 22f

private val INK = Color(0xFFFAF7EE)

private val CLOTHS = listOf(
    Color(0xFF2C6441),
    Color(0xFF7A5200),
    Color(0xFF8C3F2B),
    Color(0xFF2F4858),
    Color(0xFF5B4A6B),
    Color(0xFF4F5B2A),
)
