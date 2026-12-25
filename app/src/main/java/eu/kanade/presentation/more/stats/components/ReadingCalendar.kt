package eu.kanade.presentation.more.stats.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinDayOfWeek
import tachiyomi.domain.reading.model.ReadingActivity
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/** The past weeks as columns of days, each one darker the more was read on it. A tap names a day. */
@Composable
fun ReadingCalendar(activity: ReadingActivity, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    var selected by remember(activity.today) { mutableStateOf(activity.today) }
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val fullColor = MaterialTheme.colorScheme.primary
    val selectedColor = MaterialTheme.colorScheme.onSurface
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = modifier) {
        BoxWithConstraints {
            val weeks = (maxWidth / WEEK_WIDTH).toInt().coerceIn(1, MAX_WEEKS)
            val thisWeek = activity.currentWeek(WeekFields.of(locale).firstDayOfWeek.toKotlinDayOfWeek()).first()
            val firstDay = thisWeek - DatePeriod(days = (weeks - 1) * 7)
            val readingDays = activity.timeByDay.keys.count { it >= firstDay && activity.isReadingDay(it) }
            val summary = pluralStringResource(MR.plurals.stats_reading_days, readingDays, readingDays)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LABEL_HEIGHT + WEEK_WIDTH * 7)
                    .semantics { contentDescription = summary }
                    .pointerInput(firstDay, activity.today) {
                        detectTapGestures { offset ->
                            val week = (offset.x / WEEK_WIDTH.toPx()).toInt()
                            val weekday = ((offset.y - LABEL_HEIGHT.toPx()) / WEEK_WIDTH.toPx()).toInt()
                            if (week in 0..<weeks && weekday in 0..6) {
                                val day = firstDay + DatePeriod(days = week * 7 + weekday)
                                if (day <= activity.today) selected = day
                            }
                        }
                    },
            ) {
                val step = WEEK_WIDTH.toPx()
                val cell = Size(step - GAP.toPx(), step - GAP.toPx())
                val corner = CornerRadius(3.dp.toPx())
                repeat(weeks) { week ->
                    val weekStart = firstDay + DatePeriod(days = week * 7)
                    if (weekStart.startsNewMonth() && week < weeks - 1) {
                        val month = weekStart.toJavaLocalDate().month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)
                        drawText(textMeasurer, month, Offset(week * step, 0f), labelStyle)
                    }
                    repeat(7) { weekday ->
                        val day = weekStart + DatePeriod(days = weekday)
                        if (day > activity.today) return@repeat
                        val corners = Offset(week * step, LABEL_HEIGHT.toPx() + weekday * step)
                        drawRoundRect(
                            color = lerp(emptyColor, fullColor, activity.shadeOf(day)),
                            topLeft = corners,
                            size = cell,
                            cornerRadius = corner,
                        )
                        if (day == selected) {
                            drawRoundRect(selectedColor, corners, cell, corner, Stroke(1.5.dp.toPx()))
                        }
                    }
                }
            }
        }
        val date = remember(selected, locale) {
            selected.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        }
        Text(
            text = stringResource(MR.strings.stats_day, date, activity.timeOn(selected).inWholeMinutes),
            modifier = Modifier.padding(top = MaterialTheme.padding.small),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun LocalDate.startsNewMonth(): Boolean = (this - DatePeriod(days = 7)).month != month

/** In steps, since shades that differ by a minute can't be told apart. */
private fun ReadingActivity.shadeOf(day: LocalDate): Float {
    if (!isReadingDay(day)) return 0f
    val ofGoal = if (goal.isPositive()) timeOn(day) / goal else 1.0
    return when {
        ofGoal < 0.5 -> 0.3f
        ofGoal < 1 -> 0.55f
        ofGoal < 2 -> 0.8f
        else -> 1f
    }
}

private val WEEK_WIDTH = 17.dp
private val GAP = 3.dp
private val LABEL_HEIGHT = 18.dp
private const val MAX_WEEKS = 53
