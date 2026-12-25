package eu.kanade.tachiyomi.source.book.dropbox

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DropboxListResult(
    val entries: List<DropboxEntry>,
    val cursor: String,
    @SerialName("has_more") val hasMore: Boolean,
)

/** A file, a folder or something that was deleted, which [tag] tells apart. Only files have all of the fields. */
@Serializable
data class DropboxEntry(
    @SerialName(".tag") val tag: String = "file",
    val name: String,
    val id: String = "",
    @SerialName("path_lower") val path: String? = null,
    @SerialName("server_modified") val modified: String = "",
    val rev: String = "",
    val size: Long = 0,
)

@Serializable
data class DropboxAccount(val name: Name) {
    @Serializable
    data class Name(@SerialName("display_name") val displayName: String)
}
