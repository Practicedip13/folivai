package tachiyomi.presentation.widget.components

import android.annotation.SuppressLint
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import tachiyomi.core.common.Constants
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.widget.R
import tachiyomi.presentation.widget.ReadingGlanceWidget
import tachiyomi.presentation.widget.util.appWidgetInnerRadius

val ReadingWidgetCoverWidth = 56.dp
val ReadingWidgetCoverHeight = 84.dp

private val PADDING = 12.dp

/** @param data null while it loads. */
@SuppressLint("RestrictedApi")
@Composable
fun ReadingWidget(data: ReadingGlanceWidget.Data?, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val book = data?.book
    val intent = Intent(context, Class.forName(Constants.MAIN_ACTIVITY)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (book != null) {
            action = Constants.SHORTCUT_MANGA
            putExtra(Constants.MANGA_EXTRA, book.mangaId)
            // https://issuetracker.google.com/issues/238793260
            addCategory(book.mangaId.toString())
        }
    }
    val textColor = ColorProvider(R.color.appwidget_reading_text)
    val secondaryColor = ColorProvider(R.color.appwidget_reading_text_secondary)

    Row(
        modifier = modifier
            .clickable(actionStartActivity(intent))
            .padding(PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (data == null) return@Row
        if (book?.cover != null) {
            Image(
                provider = ImageProvider(book.cover),
                contentDescription = null,
                modifier = GlanceModifier
                    .size(ReadingWidgetCoverWidth, ReadingWidgetCoverHeight)
                    .appWidgetInnerRadius(),
                contentScale = ContentScale.Crop,
            )
            Spacer(GlanceModifier.width(12.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = book?.title ?: context.stringResource(MR.strings.today_empty_title),
                style = TextStyle(
                    color = textColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Serif,
                ),
                maxLines = 2,
            )
            Spacer(GlanceModifier.height(8.dp))
            GoalBar(
                progress = data.goalProgress,
                width = LocalSize.current.width - PADDING * 2 -
                    if (book?.cover != null) ReadingWidgetCoverWidth + 12.dp else 0.dp,
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = context.stringResource(MR.strings.goal_minutes_of, data.minutesToday, data.goalMinutes),
                style = TextStyle(color = secondaryColor, fontSize = 12.sp),
                maxLines = 1,
            )
            if (data.streak > 1) {
                Text(
                    text = context.pluralStringResource(MR.plurals.streak_days, data.streak, data.streak),
                    style = TextStyle(color = secondaryColor, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The progress bar that comes with widgets has colours of its own before Android 12. */
@SuppressLint("RestrictedApi")
@Composable
private fun GoalBar(progress: Float, width: Dp) {
    val height = 4.dp
    Box(modifier = GlanceModifier.width(width).height(height).background(R.color.appwidget_reading_track)) {
        if (progress > 0) {
            Spacer(
                GlanceModifier
                    .width(width * progress.coerceAtMost(1f))
                    .height(height)
                    .background(R.color.appwidget_reading_accent),
            )
        }
    }
}
