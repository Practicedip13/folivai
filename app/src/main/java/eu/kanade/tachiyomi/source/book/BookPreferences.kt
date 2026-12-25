package eu.kanade.tachiyomi.source.book

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class BookPreferences(preferenceStore: PreferenceStore) {

    val deviceFolder: Preference<String> = preferenceStore.getString(Preference.appStateKey("book_folder"), "")

    /** Path of the folder to look for books in, or empty for all of Dropbox. */
    val dropboxFolder: Preference<String> = preferenceStore.getString("dropbox_book_folder", "")

    /** Whether to keep every book on the device, rather than fetching each one when it is opened. */
    val dropboxKeepBooks: Preference<Boolean> = preferenceStore.getBoolean("dropbox_keep_books", false)

    val dropboxAccountName: Preference<String> =
        preferenceStore.getString(Preference.privateKey("dropbox_account_name"), "")

    val dropboxTokens: Preference<String> = preferenceStore.getString(Preference.privateKey("dropbox_tokens"), "")

    val dropboxPendingLogin: Preference<String> =
        preferenceStore.getString(Preference.privateKey("dropbox_pending_login"), "")
}
