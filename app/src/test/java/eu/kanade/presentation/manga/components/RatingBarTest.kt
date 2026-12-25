package eu.kanade.presentation.manga.components

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RatingBarTest {

    @Test
    fun `a star goes from full to half to none`() {
        nextRating(halfStars = null, tappedStar = 4) shouldBe 8
        nextRating(halfStars = 8, tappedStar = 4) shouldBe 7
        nextRating(halfStars = 7, tappedStar = 4) shouldBe null
    }

    @Test
    fun `another star replaces the rating`() {
        nextRating(halfStars = 7, tappedStar = 2) shouldBe 4
        nextRating(halfStars = 2, tappedStar = 5) shouldBe 10
    }
}
