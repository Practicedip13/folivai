package eu.kanade.presentation.more.settings.screen

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.source.book.shelf.ImportBookList
import eu.kanade.tachiyomi.util.system.launchOrToast
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Serializable
data object SettingsBooksScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_books

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val preferences = remember { context.appGraph.bookPreferences }
        val pickFolder = SettingsDataScreen.storageLocationPicker(preferences.deviceFolder)

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.book_source_device),
                preferenceItems = listOf(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.pref_book_folder),
                        subtitle = SettingsDataScreen.storageLocationText(preferences.deviceFolder),
                        onClick = { pickFolder.launchOrToast(context, null) },
                    ),
                    Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.pref_book_folder_info)),
                ),
            ),
            getDropboxGroup(),
            getImportGroup(),
        )
    }

    @Composable
    private fun getImportGroup(): Preference.PreferenceGroup {
        val context = LocalContext.current
        val importBookList = remember { context.appGraph.importBookList }
        val state by importBookList.state.collectAsStateWithLifecycle()
        val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
            if (file != null) importBookList.start(file)
        }
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.book_import_group),
            preferenceItems = listOf(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.book_import),
                    subtitle = when (val current = state) {
                        ImportBookList.State.Idle -> stringResource(MR.strings.book_import_summary)
                        ImportBookList.State.Unreadable -> stringResource(MR.strings.book_import_failed)
                        ImportBookList.State.Offline -> stringResource(MR.strings.book_import_offline)
                        is ImportBookList.State.Running ->
                            stringResource(MR.strings.book_import_running, current.done, current.total)
                        is ImportBookList.State.Done ->
                            stringResource(MR.strings.book_import_done, current.added, current.skipped)
                    },
                    // Not every file manager knows that a csv is text
                    onClick = { pickFile.launchOrToast(context, arrayOf("*/*")) },
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.book_import_info)),
            ),
        )
    }

    @Composable
    private fun getDropboxGroup(): Preference.PreferenceGroup {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val preferences = remember { context.appGraph.bookPreferences }
        val session = remember { context.appGraph.dropboxApi.session }
        val shelf = remember { context.appGraph.dropboxBookShelf }
        val sync = remember { context.appGraph.dropboxSync }

        val tokens by preferences.dropboxTokens.collectAsState()
        val accountName by preferences.dropboxAccountName.collectAsState()
        val isLoggedIn = tokens.isNotEmpty()

        val keepsBooks by preferences.dropboxKeepBooks.collectAsState()
        val keptSize by produceState(0L, keepsBooks, isLoggedIn) { value = shelf.getKeptSize() }

        var isLoggingOut by remember { mutableStateOf(false) }
        if (isLoggingOut) {
            LogoutDialog(
                onConfirm = {
                    isLoggingOut = false
                    scope.launch {
                        sync.stop()
                        shelf.logout()
                        context.toast(MR.strings.logout_success)
                    }
                },
                onDismissRequest = { isLoggingOut = false },
            )
        }

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.book_source_dropbox),
            preferenceItems = listOf(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(if (isLoggedIn) MR.strings.logout else MR.strings.login),
                    subtitle = when {
                        isLoggedIn -> stringResource(MR.strings.dropbox_logged_in_as, accountName)
                        session.isConfigured -> stringResource(MR.strings.dropbox_login_summary)
                        else -> stringResource(MR.strings.login_needs_app_id, "Dropbox")
                    },
                    onClick = {
                        when {
                            isLoggedIn -> isLoggingOut = true
                            session.isConfigured ->
                                context.openInBrowser(session.start().toString(), forceDefaultBrowser = true)
                            else -> context.toast(context.stringResource(MR.strings.login_needs_app_id, "Dropbox"))
                        }
                    },
                ),
                Preference.PreferenceItem.EditTextPreference(
                    preference = preferences.dropboxFolder,
                    title = stringResource(MR.strings.pref_dropbox_folder),
                    subtitle = preferences.dropboxFolder.collectAsState().value
                        .ifBlank { stringResource(MR.strings.pref_dropbox_folder_all) },
                    visible = isLoggedIn,
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = preferences.dropboxKeepBooks,
                    title = stringResource(MR.strings.pref_dropbox_keep_books),
                    subtitle = if (keepsBooks) {
                        stringResource(
                            MR.strings.pref_dropbox_keep_books_on,
                            Formatter.formatFileSize(context, keptSize),
                        )
                    } else {
                        stringResource(MR.strings.pref_dropbox_keep_books_off)
                    },
                    visible = isLoggedIn,
                    onValueChanged = { isEnabled ->
                        sync.stop()
                        if (!isEnabled) shelf.deleteKeptBooks()
                        true
                    },
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.dropbox_info)),
            ),
        )
    }

    @Composable
    private fun LogoutDialog(onConfirm: () -> Unit, onDismissRequest: () -> Unit) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = { Text(stringResource(MR.strings.logout_title, "Dropbox")) },
            text = { Text(stringResource(MR.strings.dropbox_logout_summary)) },
            confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(MR.strings.logout)) } },
            dismissButton = {
                TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}
