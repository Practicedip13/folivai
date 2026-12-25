package tachiyomi.domain.reading.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class ReadingPreferences(preferenceStore: PreferenceStore) {

    val dailyGoalMinutes: Preference<Int> = preferenceStore.getInt("reading_goal_minutes", 20)

    val yearlyGoalBooks: Preference<Int> = preferenceStore.getInt("reading_goal_books", 12)

    /** The paper book being read right now, see [tachiyomi.domain.reading.model.PaperSession]. */
    val paperSession: Preference<String> = preferenceStore.getString(Preference.appStateKey("paper_session"), "")
}
