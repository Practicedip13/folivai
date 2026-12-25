package eu.kanade.presentation.browse.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kanade.tachiyomi.source.book.dropbox.DropboxSync
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** Starts to fetch the books in Dropbox, and shows how far it is or what it waits for. */
@Composable
fun DropboxSyncStatus(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sync = remember { context.appGraph.dropboxSync }
    val state by sync.state.collectAsStateWithLifecycle()

    LaunchedEffect(sync) { sync.start() }

    AnimatedVisibility(visible = state != DropboxSync.State.Idle, modifier = modifier) {
        when (val current = state) {
            DropboxSync.State.Idle -> {}
            is DropboxSync.State.Running -> Running(current)
            is DropboxSync.State.Paused -> Paused(current, onContinue = sync::start)
        }
    }
}

@Composable
private fun Running(state: DropboxSync.State.Running) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
    ) {
        Text(
            text = stringResource(MR.strings.dropbox_sync_running, state.done, state.total),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { state.done.toFloat() / state.total },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MaterialTheme.padding.small),
        )
    }
}

@Composable
private fun Paused(state: DropboxSync.State.Paused, onContinue: (allowMobileData: Boolean) -> Unit) {
    val isWaitingForWifi = state.obstacle == DropboxSync.Obstacle.MobileData
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = MaterialTheme.padding.medium, end = MaterialTheme.padding.small),
    ) {
        Text(
            text = stringResource(
                when (state.obstacle) {
                    DropboxSync.Obstacle.MobileData -> MR.strings.dropbox_sync_waits_for_wifi
                    DropboxSync.Obstacle.Storage -> MR.strings.dropbox_sync_no_space
                    DropboxSync.Obstacle.Unavailable -> MR.strings.dropbox_sync_failed
                },
                state.left,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onContinue(isWaitingForWifi) }) {
            Text(
                stringResource(
                    if (isWaitingForWifi) MR.strings.dropbox_sync_use_mobile_data else MR.strings.action_retry,
                ),
            )
        }
    }
}
