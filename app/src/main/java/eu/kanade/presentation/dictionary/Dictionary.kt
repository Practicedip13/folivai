package eu.kanade.presentation.dictionary

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.theme.BookFontFamily
import eu.kanade.tachiyomi.ui.dictionary.DictionaryViewModel
import eu.kanade.tachiyomi.ui.textreader.ReadAloud
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.VolumeUp
import tachiyomi.domain.dictionary.model.DictionaryEntry
import tachiyomi.domain.dictionary.model.PartOfSpeech
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** @param asksForWord whether to start with the keyboard open, when no word is looked up yet. */
@Composable
fun Dictionary(
    state: DictionaryViewModel.State,
    onType: (String) -> Unit,
    onLookUp: (String) -> Unit,
    onGoBack: () -> Unit,
    asksForWord: Boolean,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val lookUp = { word: String ->
        // Taking the focus away as well would open it again, since a sheet gives the focus back to the field
        keyboard?.hide()
        onLookUp(word)
    }
    BackHandler(enabled = state.trail.isNotEmpty(), onBack = onGoBack)

    Column(modifier = modifier.fillMaxWidth()) {
        SearchField(query = state.query, onType = onType, onLookUp = lookUp, takesFocus = asksForWord)
        val entries = state.entries
        when {
            entries != null && entries.isNotEmpty() -> Entries(entries = entries, onLookUp = lookUp)
            entries != null || state.suggestions?.isEmpty() == true -> NotFound(word = state.query)
            state.suggestions != null -> Suggestions(words = state.suggestions, onLookUp = lookUp)
            asksForWord && state.query.isEmpty() -> Text(
                text = stringResource(MR.strings.dictionary_hint),
                modifier = Modifier.padding(MaterialTheme.padding.large),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onType: (String) -> Unit,
    onLookUp: (String) -> Unit,
    takesFocus: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onType,
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.medium)
            .focusRequester(focusRequester),
        placeholder = { Text(stringResource(MR.strings.dictionary_search)) },
        leadingIcon = { Icon(MaterialSymbols.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onType("")
                        focusRequester.requestFocus()
                        // The field may have kept the focus, and then asking for it does nothing
                        keyboard?.show()
                    },
                ) {
                    Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_reset))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onLookUp(query) }),
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
    )
    // Coming back to a word that was found, it is of more use than the keyboard
    LaunchedEffect(Unit) { if (takesFocus && query.isEmpty()) focusRequester.requestFocus() }
}

@Composable
private fun Suggestions(words: List<String>, onLookUp: (String) -> Unit) {
    LazyColumn {
        items(words) { word ->
            Text(
                text = word,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onLookUp(word) }
                    .padding(horizontal = MaterialTheme.padding.large, vertical = MaterialTheme.padding.medium),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun NotFound(word: String) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(stringResource(MR.strings.dictionary_not_found, word))
        TextLink(
            text = stringResource(MR.strings.dictionary_search_web),
            onClick = { context.openInBrowser(WIKTIONARY_URL + Uri.encode(word)) },
        )
    }
}

@Composable
private fun Entries(entries: List<DictionaryEntry>, onLookUp: (String) -> Unit) {
    val say = rememberSpeaker()
    val listState = rememberLazyListState()
    LaunchedEffect(entries) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = MaterialTheme.padding.large,
            end = MaterialTheme.padding.large,
            bottom = MaterialTheme.padding.large,
        ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        entries.groupBy { it.word }.forEach { (word, ofWord) ->
            item {
                WordHeader(word = word, onSay = { say(word) })
            }
            items(ofWord) { entry ->
                Entry(entry = entry, onLookUp = onLookUp)
            }
        }
    }
}

@Composable
private fun WordHeader(word: String, onSay: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = word,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
        IconButton(onClick = onSay) {
            Icon(
                imageVector = MaterialSymbols.Rounded.VolumeUp,
                contentDescription = stringResource(MR.strings.dictionary_say),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun Entry(entry: DictionaryEntry, onLookUp: (String) -> Unit) {
    var showsAll by rememberSaveable(entry.word, entry.partOfSpeech) { mutableStateOf(false) }
    val shown = if (showsAll) entry.meanings else entry.meanings.take(FIRST_MEANINGS)
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
        Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            Text(
                text = stringResource(entry.partOfSpeech.label),
                modifier = Modifier.alignByBaseline(),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall,
            )
            entry.pronunciation?.let {
                Text(
                    text = "/$it/",
                    modifier = Modifier.alignByBaseline(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        shown.forEachIndexed { index, meaning ->
            Meaning(
                number = (index + 1).takeIf { entry.meanings.size > 1 },
                meaning = meaning,
                onLookUp = onLookUp,
            )
        }
        if (shown.size < entry.meanings.size) {
            TextLink(
                text = stringResource(MR.strings.dictionary_show_all, entry.meanings.size),
                onClick = { showsAll = true },
            )
        }
    }
}

/** Unlike a button, it starts where the text above it does. */
@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun Meaning(number: Int?, meaning: DictionaryEntry.Meaning, onLookUp: (String) -> Unit) {
    Row {
        if (number != null) {
            Text(
                text = "$number",
                modifier = Modifier
                    .widthIn(min = 28.dp)
                    .alignByBaseline(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Column(
            modifier = Modifier.alignByBaseline(),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        ) {
            Text(text = meaning.definition, style = MaterialTheme.typography.bodyLarge)
            meaning.examples.firstOrNull()?.let {
                Text(
                    text = "“$it”",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = BookFontFamily,
                        fontStyle = FontStyle.Italic,
                    ),
                )
            }
            if (meaning.synonyms.isNotEmpty()) Synonyms(words = meaning.synonyms, onLookUp = onLookUp)
        }
    }
}

@Composable
private fun Synonyms(words: List<String>, onLookUp: (String) -> Unit) {
    val label = stringResource(MR.strings.dictionary_similar)
    val linkStyles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    Text(
        text = buildAnnotatedString {
            append(label)
            words.forEachIndexed { index, word ->
                append(if (index == 0) " " else ", ")
                withLink(LinkAnnotation.Clickable(word, linkStyles) { onLookUp(word) }) { append(word) }
            }
        },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun rememberSpeaker(): (String) -> Unit {
    val context = LocalContext.current
    val voice = remember(context) {
        ReadAloud(
            context = context,
            onPassage = {},
            onEnd = {},
            onStopped = { hasVoice -> if (!hasVoice) context.toast(MR.strings.read_aloud_no_voice) },
        )
    }
    DisposableEffect(voice) { onDispose { voice.release() } }
    return { word -> voice.speak(listOf(word), NORMAL_SPEECH_RATE) }
}

private val PartOfSpeech.label: StringResource
    get() = when (this) {
        PartOfSpeech.Noun -> MR.strings.dictionary_noun
        PartOfSpeech.Verb -> MR.strings.dictionary_verb
        PartOfSpeech.Adjective -> MR.strings.dictionary_adjective
        PartOfSpeech.Adverb -> MR.strings.dictionary_adverb
        PartOfSpeech.Pronoun -> MR.strings.dictionary_pronoun
        PartOfSpeech.Preposition -> MR.strings.dictionary_preposition
        PartOfSpeech.Conjunction -> MR.strings.dictionary_conjunction
        PartOfSpeech.Determiner -> MR.strings.dictionary_determiner
        PartOfSpeech.HelpingVerb -> MR.strings.dictionary_helping_verb
    }

private const val FIRST_MEANINGS = 3
private const val NORMAL_SPEECH_RATE = 100
private const val WIKTIONARY_URL = "https://en.wiktionary.org/wiki/Special:Search?search="
