package eu.kanade.presentation.more.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.stats.components.ReadingCalendar
import eu.kanade.presentation.more.stats.components.StatsItem
import eu.kanade.presentation.more.stats.data.StatsData
import eu.kanade.presentation.util.libraryTitleRes
import eu.kanade.presentation.util.toDurationString
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SectionCard
import tachiyomi.presentation.core.components.material.Slider
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun LazyItemScope.ReadingDaysSection(data: StatsData.Reading) {
    val activity = data.activity
    SectionCard(MR.strings.stats_reading_section) {
        ReadingCalendar(activity)
        Row(modifier = Modifier.padding(top = MaterialTheme.padding.medium)) {
            StatsItem(activity.currentStreak.toString(), stringResource(MR.strings.stats_current_streak))
            StatsItem(activity.longestStreak.toString(), stringResource(MR.strings.stats_longest_streak))
            StatsItem(
                activity.timeByDay.keys.count(activity::isReadingDay).toString(),
                stringResource(MR.strings.stats_days_this_year),
            )
        }
    }
}

@Composable
internal fun LazyItemScope.YearlyGoalSection(data: StatsData.Reading, onGoalChange: (Int) -> Unit) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    SectionCard(MR.strings.stats_goal_section) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable { showDialog = true },
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.stats_goal_progress, data.finishedThisYear, data.yearlyGoal),
                style = MaterialTheme.typography.titleLarge,
            )
            LinearProgressIndicator(
                progress = { (data.finishedThisYear.toFloat() / data.yearlyGoal).coerceAtMost(1f) },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
            )
            Text(
                text = stringResource(MR.strings.stats_goal_info),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (showDialog) {
        YearlyGoalDialog(data.yearlyGoal, onGoalChange, onDismissRequest = { showDialog = false })
    }
}

@Composable
private fun YearlyGoalDialog(goal: Int, onConfirm: (Int) -> Unit, onDismissRequest: () -> Unit) {
    var books by rememberSaveable { mutableIntStateOf(goal) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.stats_goal_section)) },
        text = {
            Column {
                Text(
                    text = pluralStringResource(MR.plurals.stats_goal_books, books, books),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Slider(value = books, onValueChange = { books = it }, valueRange = 1..MAX_YEARLY_GOAL)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(books)
                    onDismissRequest()
                },
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
internal fun LazyItemScope.TimeByTypeSection(data: StatsData.Reading) {
    val context = LocalContext.current
    val none = stringResource(MR.strings.none)
    val times = data.activity.timeByType
    val longest = times.values.maxOrNull() ?: return
    SectionCard(MR.strings.stats_time_section) {
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium)) {
            ContentType.entries.forEach { type ->
                val time = times[type] ?: return@forEach
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
                    Row {
                        Text(
                            text = stringResource(type.libraryTitleRes),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = time.toDurationString(context, fallback = none),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (time / longest).toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
            }
        }
    }
}

private const val MAX_YEARLY_GOAL = 100
