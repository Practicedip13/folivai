package eu.kanade.tachiyomi.ui.textreader

import eu.kanade.tachiyomi.ui.textreader.TextProgress.Place
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TextProgressTest {

    private val progress = TextProgress(listOf(1000, 3000, 6000))

    @Test
    fun `counts sections by their size`() {
        progress.progressAt(Place(0, 0f)) shouldBe 0
        progress.progressAt(Place(1, 0f)) shouldBe 1000
        progress.progressAt(Place(1, 0.5f)) shouldBe 2500
        progress.progressAt(Place(2, 1f)) shouldBe 10_000
    }

    @Test
    fun `only the end of the last section finishes the book`() {
        progress.progressAt(Place(0, 1f)) shouldBe 999
        progress.progressAt(Place(1, 1f)) shouldBe 3999
    }

    @Test
    fun `returns to the same place`() {
        for (section in 0..2) {
            for (fraction in listOf(0f, 0.25f, 0.6f, 1f)) {
                val place = progress.placeAt(progress.progressAt(Place(section, fraction)))
                place.section shouldBe section
                place.fraction shouldBe (fraction plusOrMinus 0.002f)
            }
        }
    }

    @Test
    fun `copes with empty sections and books`() {
        TextProgress(listOf(0, 0)).progressAt(Place(1, 1f)) shouldBe 10_000
        TextProgress(emptyList()).progressAt(Place(0, 1f)) shouldBe 0
        TextProgress(emptyList()).placeAt(500).section shouldBe 0
    }
}
