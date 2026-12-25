package eu.kanade.tachiyomi.ui.textreader

import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX
import kotlin.math.roundToInt

/**
 * Turns a place in a book, as a section and how far down it is, into progress through the whole book and back, so a
 * place survives changes to the size of the text and of the screen.
 */
class TextProgress(sectionSizes: List<Int>) {

    data class Place(val section: Int, val fraction: Float)

    private val starts: List<Int>

    init {
        val total = sectionSizes.sumOf { it.toLong() }.coerceAtLeast(1)
        starts = sectionSizes.runningFold(0L) { sum, size -> sum + size }
            .dropLast(1)
            .map { (it * TEXT_PROGRESS_MAX / total).toInt() }
    }

    fun progressAt(place: Place): Int {
        val start = starts.getOrElse(place.section) { return 0 }
        val end = starts.getOrNull(place.section + 1)
        val length = (end ?: TEXT_PROGRESS_MAX) - start
        val progress = start + (length * place.fraction.coerceIn(0f, 1f)).roundToInt()
        // The end of a section is not yet the start of the next one, or reopening the book would skip ahead
        return if (end == null) progress else progress.coerceAtMost(maxOf(start, end - 1))
    }

    fun placeAt(progress: Int): Place {
        val section = starts.indexOfLast { it <= progress }.coerceAtLeast(0)
        val start = starts.getOrElse(section) { 0 }
        val length = (starts.getOrNull(section + 1) ?: TEXT_PROGRESS_MAX) - start
        if (length <= 0) return Place(section, 0f)
        return Place(section, ((progress - start).toFloat() / length).coerceIn(0f, 1f))
    }
}
