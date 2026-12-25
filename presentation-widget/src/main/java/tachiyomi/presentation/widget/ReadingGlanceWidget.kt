package tachiyomi.presentation.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.unit.ColorProvider
import dev.zacsweers.metro.HasMemberInjections
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import mihon.core.metro.metroGraph
import mihon.presentation.widget.di.PresentationWidgetGraph
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.reading.interactor.GetReadingActivity
import tachiyomi.presentation.widget.components.LockedWidget
import tachiyomi.presentation.widget.components.ReadingWidget
import tachiyomi.presentation.widget.components.ReadingWidgetCoverHeight
import tachiyomi.presentation.widget.components.ReadingWidgetCoverWidth
import tachiyomi.presentation.widget.util.appWidgetBackgroundRadius
import tachiyomi.presentation.widget.util.loadWidgetCover

/** The title read last, and how much was read today. */
@HasMemberInjections
class ReadingGlanceWidget : GlanceAppWidget() {

    @Inject private lateinit var getHistory: GetHistory

    @Inject private lateinit var getReadingActivity: GetReadingActivity

    @Inject private lateinit var preferences: SecurityPreferences

    override val sizeMode = SizeMode.Exact

    @SuppressLint("RestrictedApi")
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        context.metroGraph<PresentationWidgetGraph>().inject(this)
        val isLocked = preferences.useAuthenticator.get()
        val modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.appwidget_reading_background))
            .appWidgetBackground()
            .appWidgetBackgroundRadius()

        provideContent {
            if (isLocked) {
                LockedWidget(foreground = ColorProvider(R.color.appwidget_reading_text), modifier = modifier)
                return@provideContent
            }
            val flow = remember { subscribe(context) }
            val data by flow.collectAsState(initial = null)
            ReadingWidget(data = data, modifier = modifier)
        }
    }

    private fun subscribe(context: Context) = combine(
        getHistory.subscribe("")
            .map { it.firstOrNull() }
            .distinctUntilChanged { old, new -> old?.mangaId == new?.mangaId && old?.coverData == new?.coverData }
            .map { last ->
                last?.let {
                    Book(
                        mangaId = it.mangaId,
                        title = it.title,
                        cover = context.loadWidgetCover(
                            cover = it.coverData,
                            width = ReadingWidgetCoverWidth,
                            height = ReadingWidgetCoverHeight,
                        ),
                    )
                }
            },
        getReadingActivity.subscribe(),
    ) { book, activity ->
        Data(
            book = book,
            minutesToday = activity.timeToday.inWholeMinutes,
            goalMinutes = activity.goal.inWholeMinutes,
            goalProgress = activity.goalProgress,
            streak = activity.currentStreak,
        )
    }
        .flowOn(Dispatchers.Default)

    data class Book(val mangaId: Long, val title: String, val cover: Bitmap?)

    data class Data(
        val book: Book?,
        val minutesToday: Long,
        val goalMinutes: Long,
        val goalProgress: Float,
        val streak: Int,
    )
}
