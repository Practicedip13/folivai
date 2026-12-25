package tachiyomi.data.dictionary

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.PartOfSpeech
import java.io.File
import java.io.FileInputStream

/** Reads the dictionary the app is installed with. */
class DictionaryFileTest {

    @Test
    fun `words are found whatever their case and accents are`() {
        dictionary.entries("habit").map { it.partOfSpeech } shouldContain PartOfSpeech.Noun
        dictionary.entries("HABIT") shouldBe dictionary.entries("habit")
        dictionary.entries("café") shouldBe dictionary.entries("cafe")
        dictionary.entries("habitx").shouldBeEmpty()
    }

    @Test
    fun `the first and the last word are found`() {
        val all = dictionary.wordsStartingWith("").map { it.word }.toList()
        dictionary.entries(all.first()).shouldNotBeEmpty()
        dictionary.entries(all.last()).shouldNotBeEmpty()
    }

    @Test
    fun `small words mean more than what WordNet has for them`() {
        dictionary.entries("he").first().partOfSpeech shouldBe PartOfSpeech.Pronoun
        dictionary.entries("whereas").single().partOfSpeech shouldBe PartOfSpeech.Conjunction
    }

    @Test
    fun `irregular forms lead to their word`() {
        dictionary.irregularBases("went") shouldBe listOf(BaseForm("go", PartOfSpeech.Verb))
        dictionary.irregularBases("children") shouldBe listOf(BaseForm("child", PartOfSpeech.Noun))
        dictionary.irregularBases("habit").shouldBeEmpty()
    }

    @Test
    fun `every entry can be read`() {
        val words = dictionary.wordsStartingWith("").map { it.word }.distinct().toList()
        words.size shouldBe 128_165
        words.filterIndexed { index, _ -> index % 500 == 0 }.forEach { word ->
            dictionary.entries(word).filter { it.word == word }.shouldNotBeEmpty()
        }
    }

    companion object {
        private val channel = FileInputStream(File("src/main/assets/dictionary.dat")).channel
        private val dictionary = DictionaryFile(channel, start = 0)

        @AfterAll
        @JvmStatic
        fun close() = channel.close()
    }
}
