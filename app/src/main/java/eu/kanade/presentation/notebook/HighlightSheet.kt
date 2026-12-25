package eu.kanade.presentation.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.ContentCopy
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.MenuBook
import mihon.icons.materialsymbols.rounded.Share
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/**
 * @param startsWithNote whether the note can be typed right away.
 * @param onOpen shows the highlight in its book, or null when that is where the sheet is.
 */
@Composable
fun HighlightSheet(
    highlight: Highlight,
    title: String,
    author: String?,
    onSave: (note: String, color: HighlightColor) -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onOpen: (() -> Unit)?,
    onDismissRequest: () -> Unit,
    startsWithNote: Boolean = false,
) {
    var isSharing by rememberSaveable { mutableStateOf(false) }
    val noteFocus = remember { FocusRequester() }
    var note by rememberSaveable(highlight.id) { mutableStateOf(highlight.note) }
    var color by rememberSaveable(highlight.id) { mutableStateOf(highlight.color) }

    if (isSharing) {
        ShareQuoteDialog(
            highlight = highlight.copy(color = color),
            title = title,
            author = author,
            onDismissRequest = { isSharing = false },
        )
    }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(MaterialTheme.padding.large),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            QuoteText(highlight = highlight.copy(color = color), maxLines = 8)
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                HighlightColor.entries.forEach { option ->
                    ColorOption(color = option, isSelected = option == color, onClick = { color = option })
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth().focusRequester(noteFocus),
                label = { Text(stringResource(MR.strings.highlight_note)) },
                minLines = 2,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            LaunchedEffect(Unit) { if (startsWithNote) noteFocus.requestFocus() }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDelete) {
                    Icon(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.action_delete))
                }
                IconButton(onClick = onCopy) {
                    Icon(MaterialSymbols.Rounded.ContentCopy, stringResource(MR.strings.action_copy_to_clipboard))
                }
                IconButton(onClick = { isSharing = true }) {
                    Icon(MaterialSymbols.Rounded.Share, stringResource(MR.strings.action_share))
                }
                if (onOpen != null) {
                    IconButton(onClick = onOpen) {
                        Icon(MaterialSymbols.Rounded.MenuBook, stringResource(MR.strings.highlight_open))
                    }
                }
                Button(
                    onClick = {
                        onSave(note, color)
                        onDismissRequest()
                    },
                    modifier = Modifier.padding(start = MaterialTheme.padding.small).weight(1f),
                ) {
                    Text(stringResource(MR.strings.action_save))
                }
            }
        }
    }
}

@Composable
private fun ColorOption(color: HighlightColor, isSelected: Boolean, onClick: () -> Unit) {
    val name = stringResource(color.label)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(6.dp)
            .border(
                width = 2.dp,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape,
            )
            .padding(5.dp)
            .background(color.marker.copy(alpha = 1f), CircleShape),
    )
}

private val HighlightColor.label: StringResource
    get() = when (this) {
        HighlightColor.Amber -> MR.strings.highlight_color_amber
        HighlightColor.Leaf -> MR.strings.highlight_color_leaf
        HighlightColor.Rose -> MR.strings.highlight_color_rose
        HighlightColor.Sky -> MR.strings.highlight_color_sky
    }
