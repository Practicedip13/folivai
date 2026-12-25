package tachiyomi.domain.source.model

import java.security.MessageDigest

/** The ids of sources that novel plugins provide, which can be told from others even when the plugin is gone. */
object NovelSourceIds {

    private const val MARK = 0x4E4F56L
    private const val HASH_BYTES = 5

    fun of(pluginId: String): Long {
        val hash = MessageDigest.getInstance("MD5").digest(pluginId.toByteArray())
        return hash.take(HASH_BYTES).fold(MARK) { id, byte -> (id shl Byte.SIZE_BITS) or (byte.toLong() and 0xFF) }
    }

    operator fun contains(id: Long): Boolean = id ushr (HASH_BYTES * Byte.SIZE_BITS) == MARK
}
