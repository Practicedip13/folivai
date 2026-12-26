package eu.kanade.presentation.paper

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.paper.PaperReadingViewModel
import eu.kanade.tachiyomi.ui.paper.PaperReadingViewModel.Dialog
import kotlinx.coroutines.delay
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.EditNote
import mihon.icons.materialsymbols.rounded.Numbers
import tachiyomi.domain.reading.model.PaperSession
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Composable
fun PaperReadingScreen(
    state: PaperReadingViewModel.State,
    viewModel: PaperReadingViewModel,
    onNavigateUp: () -> Unit,
) {
    // The timer keeps its place on a short screen, and the cover gives way
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val coverHeight = (screenHeight * 0.24f).coerceAtMost(220.dp)
    val isShort = screenHeight < 480.dp
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = state.title.takeIf { isShort },
                navigateUp = onNavigateUp,
                actions = {
                    IconButton(onClick = { viewModel.showDialog(Dialog.PageCount) }) {
                        Icon(MaterialSymbols.Rounded.Numbers, stringResource(MR.strings.paper_set_page_count))
                    }
                    if (state.session != null) {
                        IconButton(onClick = { viewModel.showDialog(Dialog.Discard) }) {
                            Icon(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.paper_discard))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            if (!state.isLoading) Actions(state = state, viewModel = viewModel)
        },
    ) { contentPadding ->
        if (state.isLoading) {
            LoadingScreen()
            return@Scaffold
        }
        if (isShort) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = MaterialTheme.padding.large)
                .padding(bottom = MaterialTheme.padding.large),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MangaCover.Book(
                data = state.cover,
                modifier = Modifier.heightIn(max = coverHeight),
                shape = MaterialTheme.shapes.small,
                title = state.title,
            )
            Text(
                text = state.title,
                modifier = Modifier.padding(top = MaterialTheme.padding.medium),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
            )
            state.author?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    val onDismissRequest = { viewModel.showDialog(null) }
    when (state.dialog) {
        Dialog.Finish -> FinishDialog(state, viewModel, onDismissRequest)
        Dialog.PageCount -> PageCountDialog(state.pageCount, viewModel::setPageCount, onDismissRequest)
        Dialog.Quote -> QuoteDialog(state.startPage, viewModel::saveQuote, onDismissRequest)
        Dialog.Discard -> DiscardDialog(viewModel::discardSession, onDismissRequest)
        null -> Unit
    }
}

@Composable
private fun startLabel(state: PaperReadingViewModel.State): String {
    val pageCount = state.pageCount ?: return stringResource(MR.strings.paper_no_page_count)
    return if (state.startPage == 0) {
        pluralStringResource(MR.plurals.page_count, pageCount, pageCount)
    } else {
        stringResource(MR.strings.reading_page_of, state.startPage, pageCount)
    }
}

@Composable
private fun Timer(session: PaperSession?, modifier: Modifier = Modifier) {
    val elapsed by produceState(session?.elapsed(Clock.System.now()) ?: Duration.ZERO, session) {
        value = session?.elapsed(Clock.System.now()) ?: Duration.ZERO
        while (session?.isRunning == true) {
            delay(1.seconds)
            value = session.elapsed(Clock.System.now())
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    Text(
        text = elapsed.toComponents { hours, minutes, seconds, _ ->
            if (hours > 0) {
                String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(locale, "%02d:%02d", minutes, seconds)
            }
        },
        modifier = modifier,
        style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum, lnum"),
    )
}

@Composable
private fun Actions(state: PaperReadingViewModel.State, viewModel: PaperReadingViewModel) {
    val session = state.session
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .wrapContentWidth()
            .widthIn(max = 420.dp)
            .navigationBarsPadding()
            .padding(horizontal = MaterialTheme.padding.large, vertical = MaterialTheme.padding.small),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Timer(session = session)
        Text(
            text = startLabel(state),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
        )
        Row(
            modifier = Modifier.padding(top = MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Button(onClick = viewModel::toggleTimer, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(
                    text = stringResource(
                        when {
                            session == null -> MR.strings.paper_start
                            session.isRunning -> MR.strings.paper_pause
                            else -> MR.strings.paper_resume
                        },
                    ),
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = { viewModel.showDialog(Dialog.Finish) },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text(
                    text = stringResource(if (session == null) MR.strings.paper_log else MR.strings.paper_finish),
                    textAlign = TextAlign.Center,
                )
            }
        }
        TextButton(onClick = { viewModel.showDialog(Dialog.Quote) }) {
            Icon(MaterialSymbols.Rounded.EditNote, contentDescription = null)
            Text(
                text = stringResource(MR.strings.paper_add_quote),
                modifier = Modifier.padding(start = MaterialTheme.padding.small),
            )
        }
    }
}

@Composable
private fun FinishDialog(
    state: PaperReadingViewModel.State,
    viewModel: PaperReadingViewModel,
    onDismissRequest: () -> Unit,
) {
    val elapsed = rememberSaveable {
        val time = state.session?.elapsed(Clock.System.now()) ?: Duration.ZERO
        // Half a minute or more counts as one
        (time + 30.seconds).inWholeMinutes.toInt()
    }
    var page by rememberSaveable { mutableStateOf(state.startPage.takeIf { it > 0 }?.toString().orEmpty()) }
    var minutes by rememberSaveable { mutableStateOf(elapsed.takeIf { it > 0 }?.toString().orEmpty()) }
    val pageNumber = page.toIntOrNull()
    val pageCount = state.pageCount
    val isPageValid = pageCount == null || (pageNumber != null && pageNumber in 0..pageCount)
    val minuteCount = if (minutes.isEmpty()) 0 else minutes.toIntOrNull()
    val areMinutesValid = minuteCount != null && minuteCount <= MAX_MINUTES

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.paper_finish_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            ) {
                // Side by side, both stay in sight above the keyboard
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    if (pageCount != null) {
                        NumberField(
                            value = page,
                            onValueChange = { page = it },
                            label = stringResource(MR.strings.paper_page),
                            modifier = Modifier.weight(1f),
                            isError = page.isNotEmpty() && !isPageValid,
                            supportingText = stringResource(MR.strings.paper_page_range, pageCount),
                            isAskedFirst = true,
                        )
                    }
                    NumberField(
                        value = minutes,
                        onValueChange = { minutes = it },
                        label = stringResource(MR.strings.paper_minutes),
                        modifier = Modifier.weight(1f),
                        isError = !areMinutesValid,
                    )
                }
                if (pageCount != null) {
                    OutlinedButton(
                        onClick = { viewModel.finish(pageCount, minuteCount ?: 0) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = areMinutesValid,
                    ) {
                        Text(stringResource(MR.strings.paper_finished_book))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { viewModel.finish(pageNumber ?: 0, minuteCount ?: 0) },
                enabled = isPageValid && areMinutesValid,
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun PageCountDialog(pageCount: Int?, onConfirm: (Int) -> Unit, onDismissRequest: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(pageCount?.toString().orEmpty()) }
    val number = value.toIntOrNull()?.takeIf { it in 1..MAX_PAGES }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.paper_set_page_count)) },
        text = {
            NumberField(
                value = value,
                onValueChange = { value = it },
                label = stringResource(MR.strings.paper_book_pages),
                isError = value.isNotEmpty() && number == null,
                isAskedFirst = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    number?.let(onConfirm)
                    onDismissRequest()
                },
                enabled = number != null,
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
private fun QuoteDialog(startPage: Int, onConfirm: (String, String, Int?) -> Unit, onDismissRequest: () -> Unit) {
    var quote by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(startPage.takeIf { it > 0 }?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.paper_add_quote)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                OutlinedTextField(
                    value = quote,
                    onValueChange = { quote = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(MR.strings.highlight_quote)) },
                    minLines = 3,
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(MR.strings.highlight_note)) },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                NumberField(
                    value = page,
                    onValueChange = { page = it },
                    label = stringResource(MR.strings.paper_page),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(quote, note, page.toIntOrNull()) }, enabled = quote.isNotBlank()) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
private fun DiscardDialog(onConfirm: () -> Unit, onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        text = { Text(stringResource(MR.strings.paper_discard_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(MR.strings.paper_discard)) }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

/** @param isAskedFirst whether it is ready to type in when it appears, over what it held. */
@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    isAskedFirst: Boolean = false,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(value, TextRange(0, value.length)))
    }
    val focusRequester = remember { FocusRequester() }
    if (isAskedFirst) LaunchedEffect(focusRequester) { focusRequester.requestFocus() }

    OutlinedTextField(
        value = field,
        onValueChange = { changed ->
            if (changed.text.length <= MAX_DIGITS && changed.text.all(Char::isDigit)) {
                field = changed
                onValueChange(changed.text)
            }
        },
        modifier = modifier.focusRequester(focusRequester),
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

private const val MAX_DIGITS = 5
private const val MAX_PAGES = 30_000
private const val MAX_MINUTES = 24 * 60
