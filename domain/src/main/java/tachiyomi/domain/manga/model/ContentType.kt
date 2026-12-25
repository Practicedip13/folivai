package tachiyomi.domain.manga.model

/**
 * What an entry is, which decides its library tab, its reader, its trackers and how its progress is counted.
 */
enum class ContentType(val code: Int) {
    Manga(0),
    Novel(1),
    Book(2),
    ;

    /** Whether the entry is read as text, with progress out of [TEXT_PROGRESS_MAX] instead of a page. */
    val isText: Boolean
        get() = this != Manga

    companion object {
        const val TEXT_PROGRESS_MAX = 10_000

        fun fromCode(code: Int): ContentType? = entries.find { it.code == code }
    }
}
