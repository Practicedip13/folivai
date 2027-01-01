package eu.kanade.presentation.notebook

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.theme.BookFontFamily
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor

/** The marker the text is marked with. It is see-through, so the text under it keeps its contrast on any page. */
val HighlightColor.marker: Color
    get() = when (this) {
        HighlightColor.Amber -> Color(0x66F2B33D)
        HighlightColor.Leaf -> Color(0x666DBB7A)
        HighlightColor.Rose -> Color(0x66E98A9A)
        HighlightColor.Sky -> Color(0x666FB1E0)
    }

/** A quote as it looks in the book, with the marker still on it. */
@Composable
fun QuoteText(
    highlight: Highlight,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(background = highlight.color.marker)) { append(highlight.quote) }
        },
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = BookFontFamily,
            fontSize = 16.sp,
            lineHeight = 25.sp,
        ),
    )
}
