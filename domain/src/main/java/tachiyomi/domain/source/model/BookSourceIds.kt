package tachiyomi.domain.source.model

/** The built-in sources that list books. */
object BookSourceIds {
    const val DEVICE = 1L
    const val DROPBOX = 2L

    /** Books read on paper, which have no file here. */
    const val PAPER = 3L

    val all: Set<Long> = setOf(DEVICE, DROPBOX, PAPER)
}
