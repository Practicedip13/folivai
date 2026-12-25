package tachiyomi.domain.dictionary

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.dictionary.interactor.LookUpWord
import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.DictionaryEntry
import tachiyomi.domain.dictionary.model.PartOfSpeech
import tachiyomi.domain.dictionary.repository.DictionaryRepository

class LookUpWordTest {

    private val lookUpWord = LookUpWord(
        FakeDictionary(
            entries = listOf(
                entry("turkey", PartOfSpeech.Noun),
                entry("Turkey", PartOfSpeech.Noun),
                entry("habit", PartOfSpeech.Noun),
                entry("run", PartOfSpeech.Noun),
                entry("run", PartOfSpeech.Verb),
                entry("running", PartOfSpeech.Noun),
                entry("his", PartOfSpeech.Pronoun),
                entry("hi", PartOfSpeech.Noun),
                entry("pass", PartOfSpeech.Verb),
                entry("pas", PartOfSpeech.Noun),
                entry("take off", PartOfSpeech.Verb),
            ),
            irregular = mapOf("running" to BaseForm("run", PartOfSpeech.Verb)),
        ),
    )

    private suspend fun found(text: String) = lookUpWord.await(text).map { it.word to it.partOfSpeech }

    @Test
    fun `a word is found without what surrounds it in the book`() = runTest {
        found(" “ha\u00ADbit,” ") shouldBe listOf("habit" to PartOfSpeech.Noun)
        found("take\n  off") shouldBe listOf("take off" to PartOfSpeech.Verb)
    }

    @Test
    fun `forms lead to the word they are of, as the same part of speech`() = runTest {
        found("Habits") shouldBe listOf("habit" to PartOfSpeech.Noun)
        found("habit’s") shouldBe listOf("habit" to PartOfSpeech.Noun)
        found("running") shouldBe listOf("running" to PartOfSpeech.Noun, "run" to PartOfSpeech.Verb)
    }

    @Test
    fun `what only looks like a form isn't taken for one`() = runTest {
        found("his") shouldBe listOf("his" to PartOfSpeech.Pronoun)
        found("pass") shouldBe listOf("pass" to PartOfSpeech.Verb)
    }

    @Test
    fun `the word as it was written comes first`() = runTest {
        found("Turkey").first().first shouldBe "Turkey"
        found("turkey").first().first shouldBe "turkey"
    }

    @Test
    fun `nothing is found for what isn't a word`() = runTest {
        found("").shouldBeEmpty()
        found("…").shouldBeEmpty()
        found("habit ".repeat(100)).shouldBeEmpty()
    }

    private fun entry(word: String, partOfSpeech: PartOfSpeech) =
        DictionaryEntry(word, partOfSpeech, pronunciation = null, meanings = emptyList())

    private class FakeDictionary(
        private val entries: List<DictionaryEntry>,
        private val irregular: Map<String, BaseForm>,
    ) : DictionaryRepository {
        override suspend fun getEntries(word: String) = entries.filter { it.word.equals(word, ignoreCase = true) }

        override suspend fun getIrregularBases(word: String) = listOfNotNull(irregular[word.lowercase()])

        override suspend fun getWordsStartingWith(prefix: String, limit: Int) = emptyList<String>()
    }
}
