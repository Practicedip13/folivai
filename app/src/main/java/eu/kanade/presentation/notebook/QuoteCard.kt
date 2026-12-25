package eu.kanade.presentation.notebook

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import eu.kanade.presentation.theme.BookFontFamily
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.util.system.shareText
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Eco
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import java.io.IOException

/** Shows the quote as the picture that would be shared, next to sharing only its text. */
@Composable
fun ShareQuoteDialog(
    highlight: Highlight,
    title: String,
    author: String?,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picture = rememberGraphicsLayer()

    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            QuoteCard(
                highlight = highlight,
                title = title,
                author = author,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .drawWithContent {
                        picture.record { this@drawWithContent.drawContent() }
                        drawLayer(picture)
                    },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                TextButton(
                    onClick = {
                        context.shareText(quoteWithSource(highlight.quote, title, author), title)
                        onDismissRequest()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.quote_share_text))
                }
                Button(
                    onClick = {
                        scope.launch {
                            context.sharePicture(picture.toImageBitmap().asAndroidBitmap())
                            onDismissRequest()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.quote_share_picture))
                }
            }
        }
    }
}

fun quoteWithSource(quote: String, title: String, author: String?): String =
    "“$quote”\n\n${listOfNotNull(title, author).joinToString()}"

private suspend fun Context.sharePicture(picture: Bitmap) {
    try {
        val uri = withContext(Dispatchers.IO) {
            // One from the graphics memory can't be written to a file on every device
            val copy = picture.copy(Bitmap.Config.ARGB_8888, false)
            appGraph.imageSaver.save(Image.Cover(copy, name = "quote", location = Location.Cache))
        }
        startActivity(uri.toShareIntent(this))
    } catch (e: IOException) {
        logcat(LogPriority.ERROR, e)
        toast(MR.strings.error_sharing_cover)
    }
}

/** It is made to leave the app, so it looks the same in every theme. */
@Composable
private fun QuoteCard(highlight: Highlight, title: String, author: String?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(4f / 5f)
            .background(highlight.color.paper)
            .padding(28.dp),
    ) {
        Text(
            text = "“${highlight.quote}”",
            modifier = Modifier.fillMaxWidth().weight(1f),
            color = INK,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 30.sp, stepSize = 1.sp),
            fontFamily = BookFontFamily,
            lineHeight = 1.4.em,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = INK,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (author != null) {
                    Text(
                        text = author,
                        color = INK.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Icon(MaterialSymbols.RoundedFilled.Eco, contentDescription = null, Modifier.size(20.dp), tint = LEAF)
        }
    }
}

private val INK = Color(0xFF20211B)
private val LEAF = Color(0xFF2C6441)

private val HighlightColor.paper: Color
    get() = when (this) {
        HighlightColor.Amber -> Color(0xFFF8E6BC)
        HighlightColor.Leaf -> Color(0xFFD3E8D3)
        HighlightColor.Rose -> Color(0xFFF6D8DB)
        HighlightColor.Sky -> Color(0xFFD6E6F2)
    }
