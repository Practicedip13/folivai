package eu.kanade.presentation.textreader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.theme.BookFontFamily
import eu.kanade.tachiyomi.ui.textreader.TextMatch
import eu.kanade.tachiyomi.ui.textreader.TextReaderViewModel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun TextSearchSheet(
    search: TextReaderViewModel.Search,
    sections: List<String>,
    onQueryChange: (String) -> Unit,
    onSelect: (TextMatch) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var query by rememberSaveable { mutableStateOf(search.query) }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.fillMaxHeight()) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.padding.medium)
                    .focusRequester(focusRequester),
                placeholder = { Text(stringResource(MR.strings.text_reader_search)) },
                leadingIcon = { Icon(MaterialSymbols.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                onQueryChange("")
                            },
                        ) {
                            Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_reset))
                        }
                    }
                },
                textStyle = MaterialTheme.typography.bodyLarge,
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
            )
            when {
                search.isSearching -> LinearProgressIndicator(Modifier.fillMaxWidth())
                search.query.isNotBlank() && search.matches.isEmpty() -> Text(
                    text = stringResource(MR.strings.no_results_found),
                    modifier = Modifier.padding(MaterialTheme.padding.large),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn {
                items(search.matches) { match ->
                    MatchItem(
                        match = match,
                        section = sections.getOrNull(match.section).orEmpty(),
                        onClick = { onSelect(match) },
                    )
                }
            }
        }
    }
    // Coming back to what was found, the list is of more use than the keyboard
    LaunchedEffect(Unit) { if (search.query.isEmpty()) focusRequester.requestFocus() }
}

@Composable
private fun MatchItem(match: TextMatch, section: String, onClick: () -> Unit) {
    val found = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.large, vertical = MaterialTheme.padding.medium),
    ) {
        Text(
            text = section,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = buildAnnotatedString {
                append(match.snippet)
                addStyle(found, match.match.first, match.match.last + 1)
            },
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = BookFontFamily),
        )
    }
}
