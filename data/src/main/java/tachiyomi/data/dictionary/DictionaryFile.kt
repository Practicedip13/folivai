package tachiyomi.data.dictionary

import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.DictionaryEntry
import tachiyomi.domain.dictionary.model.PartOfSpeech
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.text.Normalizer
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Reads the file that `data/dictionary/build_dictionary.py` builds.
 *
 * It holds lines in the order of their keys, compressed in blocks. In front of them is the first key and the size of
 * each block, which is all that stays in memory. A line is either an entry (key, word, part of speech, pronunciation
 * and meanings) or lists what an irregular form comes from (key, nothing, and base forms).
 *
 * @param start where it begins in [channel], since it is read from inside the installed app.
 */
class DictionaryFile(private val channel: FileChannel, start: Long) {

    private val blocks: List<Block>

    init {
        val header = read(start, Int.SIZE_BYTES * 2)
        val count = header.getInt()
        val indexSize = header.getInt()
        val index = read(start + header.capacity(), indexSize)
        var offset = start + header.capacity() + indexSize
        blocks = List(count) {
            val firstKey = ByteArray(index.getShort().toInt())
            index.get(firstKey)
            val size = index.getInt()
            Block(firstKey.decodeToString(), offset, size).also { offset += size }
        }
    }

    fun entries(word: String): List<DictionaryEntry> = linesOf(word).filterNot(::isForm).map(::toEntry)

    fun irregularBases(word: String): List<BaseForm> = linesOf(word).filter(::isForm).flatMap { fields ->
        fields.drop(2).map { field ->
            val (code, base) = field.split(PART)
            BaseForm(base, partOfSpeech(code))
        }
    }

    fun wordsStartingWith(prefix: String): Sequence<Word> {
        val key = keyOf(prefix)
        return linesFrom(key)
            .takeWhile { it.startsWith(key) }
            .map { it.split(FIELD) }
            .filterNot(::isForm)
            .map { fields -> Word(fields[1], meanings = fields.size - MEANINGS_AT) }
    }

    private fun linesOf(word: String): List<List<String>> {
        val key = keyOf(word)
        return linesFrom(key)
            .takeWhile { it.startsWith(key + FIELD) }
            .map { it.split(FIELD) }
            .toList()
    }

    private fun linesFrom(key: String): Sequence<String> {
        val found = blocks.binarySearchBy(key) { it.firstKey }
        // Otherwise it is where the key would go, which is after the block that may hold it
        val first = if (found >= 0) found else (-found - 2).coerceAtLeast(0)
        return blocks.subList(first, blocks.size).asSequence()
            .flatMap { it.lines() }
            .dropWhile { it.substringBefore(FIELD) < key }
    }

    private fun Block.lines(): List<String> {
        val packed = ByteArrayInputStream(read(offset, size).array())
        return InflaterInputStream(packed, Inflater(true)).use { it.readBytes().decodeToString() }
            .removeSuffix("\n")
            .split('\n')
    }

    private fun read(position: Long, size: Int): ByteBuffer {
        val buffer = ByteBuffer.allocate(size)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, position + buffer.position()) < 0) throw EOFException()
        }
        buffer.flip()
        return buffer
    }

    private fun isForm(fields: List<String>) = fields[1].isEmpty()

    private fun toEntry(fields: List<String>) = DictionaryEntry(
        word = fields[1],
        partOfSpeech = partOfSpeech(fields[2]),
        pronunciation = fields[3].ifEmpty { null },
        meanings = fields.drop(MEANINGS_AT).map { field ->
            val (definition, examples, synonyms) = field.split(PART)
            DictionaryEntry.Meaning(definition, examples.toItems(), synonyms.toItems())
        },
    )

    private fun String.toItems() = if (isEmpty()) emptyList() else split(ITEM)

    private fun partOfSpeech(code: String) = PartOfSpeech.entries.first { it.code == code.single() }

    class Word(val word: String, val meanings: Int)

    private class Block(val firstKey: String, val offset: Long, val size: Int)

    private companion object {
        const val FIELD = '\t'
        const val PART = '\u001F'
        const val ITEM = '\u001E'
        const val MEANINGS_AT = 4

        val MARKS = Regex("\\p{Mn}+")

        /** Has to be the same as in the script. */
        fun keyOf(word: String): String =
            Normalizer.normalize(word.lowercase().replace('’', '\''), Normalizer.Form.NFD).replace(MARKS, "")
    }
}
