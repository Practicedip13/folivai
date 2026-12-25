package eu.kanade.presentation.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.BranchDay
import eu.kanade.presentation.components.ReadingBranch
import eu.kanade.presentation.components.ReadingProgressBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.notebook.QuoteText
import eu.kanade.tachiyomi.ui.today.TodayViewModel
import eu.kanade.tachiyomi.ui.today.TodayViewModel.InProgress
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinDayOfWeek
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AutoStories
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Explore
import mihon.icons.materialsymbols.rounded.Folder
import mihon.icons.materialsymbols.rounded.FormatQuote
import mihon.icons.materialsymbols.rounded.History
import mihon.icons.materialsymbols.rounded.QueryStats
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.reading.model.ReadingActivity
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.Slider
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.time.Duration
import tachiyomi.domain.manga.model.MangaCover as MangaCoverData

@Composable
fun TodayScreen(
    state: TodayViewModel.State,
    onContinue: (InProgress) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenTimer: (Long) -> Unit,
    onOpenStats: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNotebook: () -> Unit,
    onEditGoal: () -> Unit,
    onAddFiles: () -> Unit,
    onAddPaperBook: () -> Unit,
    onBrowse: () -> Unit,
) {
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.relative_time_today),
                actions = {
                    IconButton(onClick = onOpenNotebook) {
                        Icon(MaterialSymbols.Rounded.FormatQuote, stringResource(MR.strings.label_notebook))
                    }
                    IconButton(onClick = onOpenHistory) {
                        Icon(MaterialSymbols.Rounded.History, stringResource(MR.strings.label_recent_manga))
                    }
                    IconButton(onClick = onOpenStats) {
                        Icon(MaterialSymbols.Rounded.QueryStats, stringResource(MR.strings.label_stats))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        val activity = state.activity
        if (state.isLoading || activity == null) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(bottom = MaterialTheme.padding.large),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.large),
        ) {
            val current = state.inProgress.firstOrNull()
            if (current != null) {
                item(key = "continue") {
                    val isTimed = state.paperSession?.mangaId == current.mangaId
                    ContinueReading(
                        entry = current,
                        actionLabel = if (isTimed) MR.strings.paper_open_timer else MR.strings.action_continue_reading,
                        onContinue = { onContinue(current) },
                        onOpenEntry = { onOpenEntry(current.mangaId) },
                    )
                }
            }
            // The timer goes on when another title was read since, and has to be reachable
            val timedId = state.paperSession?.mangaId
            if (timedId != null && timedId != current?.mangaId) {
                item(key = "timer") {
                    Button(
                        onClick = { onOpenTimer(timedId) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium),
                    ) {
                        Text(stringResource(MR.strings.paper_open_timer))
                    }
                }
            }
            if (state.isEmpty) {
                item(key = "start") {
                    FirstSteps(onAddFiles = onAddFiles, onAddPaperBook = onAddPaperBook, onBrowse = onBrowse)
                }
            }
            item(key = "goal") {
                DailyGoal(activity = activity, onClick = onEditGoal)
            }
            val others = state.inProgress.drop(1)
            if (others.isNotEmpty()) {
                item(key = "others") {
                    Shelf(title = MR.strings.today_also_reading) {
                        items(others, key = { it.mangaId }) {
                            ShelfItem(
                                cover = it.cover,
                                title = it.title,
                                subtitle = positionLabel(it.position),
                                onClick = { onContinue(it) },
                                fraction = it.fraction,
                            )
                        }
                    }
                }
            }
            state.highlight?.let { highlight ->
                item(key = "highlight") {
                    DailyHighlight(highlight = highlight, onClick = onOpenNotebook)
                }
            }
            if (state.unread.isNotEmpty()) {
                item(key = "unread") {
                    Shelf(title = MR.strings.today_unread) {
                        items(state.unread, key = Manga::id) {
                            ShelfItem(
                                cover = it.asMangaCover(),
                                title = it.title,
                                subtitle = it.author,
                                onClick = { onOpenEntry(it.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueReading(
    entry: InProgress,
    actionLabel: StringResource,
    onContinue: () -> Unit,
    onOpenEntry: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium)
            .padding(top = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Surface(shape = MaterialTheme.shapes.small, shadowElevation = 6.dp) {
            MangaCover.Book(
                data = entry.cover,
                modifier = Modifier.width(128.dp),
                contentDescription = entry.title,
                shape = MaterialTheme.shapes.small,
                title = entry.title,
                onClick = onOpenEntry,
            )
        }
        Column(modifier = Modifier.weight(1f).heightIn(min = 192.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(
                    text = entry.title,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineSmall,
                )
                entry.author?.let {
                    Text(
                        text = it,
                        modifier = Modifier.padding(top = MaterialTheme.padding.extraSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Column(
                modifier = Modifier.padding(top = MaterialTheme.padding.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Text(
                    text = positionLabel(entry.position),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
                ReadingProgressBar(progress = entry.fraction, modifier = Modifier.fillMaxWidth())
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(actionLabel), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun positionLabel(position: InProgress.Position): String = when (position) {
    is InProgress.Position.Page -> if (position.page == 0) {
        pluralStringResource(MR.plurals.page_count, position.pageCount, position.pageCount)
    } else {
        stringResource(MR.strings.reading_page_of, position.page, position.pageCount)
    }
    is InProgress.Position.Percent -> stringResource(MR.strings.chapter_progress_percent, position.percent)
    is InProgress.Position.Named -> position.name
}

@Composable
private fun DailyGoal(activity: ReadingActivity, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(
                        MR.strings.goal_minutes_of,
                        activity.timeToday.inWholeMinutes,
                        activity.goal.inWholeMinutes,
                    ),
                    modifier = Modifier.padding(end = MaterialTheme.padding.medium),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (activity.currentStreak > 0) {
                    Text(
                        text = pluralStringResource(
                            MR.plurals.streak_days,
                            activity.currentStreak,
                            activity.currentStreak,
                        ),
                        modifier = Modifier.align(Alignment.CenterVertically),
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            ReadingBranch(
                days = activity.toBranch(LocalConfiguration.current.locales[0]),
                modifier = Modifier.padding(top = MaterialTheme.padding.small),
            )
        }
    }
}

@Composable
private fun ReadingActivity.toBranch(locale: Locale): List<BranchDay> =
    currentWeek(WeekFields.of(locale).firstDayOfWeek.toKotlinDayOfWeek()).map { day ->
        val dayOfWeek = day.dayOfWeek.toJavaDayOfWeek()
        val fill = if (goal.isPositive()) (timeOn(day) / goal).toFloat().coerceAtMost(1f) else 1f
        BranchDay(
            label = dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale),
            description = "${dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)}: " +
                stringResource(MR.strings.goal_minutes, timeOn(day).inWholeMinutes),
            fill = fill.takeIf { day <= today },
            isToday = day == today,
        )
    }

@Composable
private fun DailyHighlight(highlight: HighlightWithBook, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ShelfTitle(MR.strings.today_highlight)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        ) {
            QuoteText(highlight = highlight.highlight, maxLines = 6)
            Text(
                text = listOfNotNull(highlight.title, highlight.author).joinToString(),
                modifier = Modifier.padding(top = MaterialTheme.padding.small),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ShelfTitle(title: StringResource) {
    Text(
        text = stringResource(title),
        modifier = Modifier
            .padding(horizontal = MaterialTheme.padding.medium)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun Shelf(title: StringResource, content: LazyListScope.() -> Unit) {
    Column {
        ShelfTitle(title)
        LazyRow(
            contentPadding = PaddingValues(
                horizontal = MaterialTheme.padding.medium,
                vertical = MaterialTheme.padding.small,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun ShelfItem(
    cover: MangaCoverData,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    fraction: Float? = null,
) {
    Column(modifier = Modifier.width(104.dp).clickable(onClick = onClick)) {
        MangaCover.Book(
            data = cover,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            title = title,
        )
        if (fraction != null) {
            ReadingProgressBar(progress = fraction, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = 6.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun FirstSteps(onAddFiles: () -> Unit, onAddPaperBook: () -> Unit, onBrowse: () -> Unit) {
    Column {
        Text(
            text = stringResource(MR.strings.today_empty_title),
            modifier = Modifier
                .padding(horizontal = MaterialTheme.padding.medium)
                .padding(top = MaterialTheme.padding.small, bottom = MaterialTheme.padding.small)
                .semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
        FirstStep(
            MaterialSymbols.Rounded.Folder,
            MR.strings.today_add_files,
            MR.strings.today_add_files_info,
            onAddFiles,
        )
        FirstStep(
            MaterialSymbols.Rounded.AutoStories,
            MR.strings.today_add_paper,
            MR.strings.today_add_paper_info,
            onAddPaperBook,
        )
        FirstStep(
            MaterialSymbols.Rounded.Download,
            MR.strings.book_import,
            MR.strings.book_import_summary,
            onAddFiles,
        )
        FirstStep(MaterialSymbols.Rounded.Explore, MR.strings.today_browse, MR.strings.today_browse_info, onBrowse)
    }
}

@Composable
private fun FirstStep(icon: ImageVector, title: StringResource, info: StringResource, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(info),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun GoalDialog(goal: Duration, onConfirm: (Int) -> Unit, onDismissRequest: () -> Unit) {
    var steps by rememberSaveable { mutableIntStateOf(goal.inWholeMinutes.toInt() / GOAL_STEP) }
    val minutes = steps * GOAL_STEP
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.goal_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(MR.strings.goal_minutes, minutes),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Slider(
                    value = steps,
                    onValueChange = { steps = it },
                    valueRange = 1..MAX_GOAL / GOAL_STEP,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(minutes)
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

private const val GOAL_STEP = 5
private const val MAX_GOAL = 120
