package eu.kanade.tachiyomi.ui.textreader

/** What the parts of a book are called. A chapter is often split over several of them, and only the first has a title. */
object TextContents {

    /**
     * @param start name of what comes before the first title, such as the cover.
     * @param untitled name of a part, by its number, in a book without any titles.
     */
    fun namesOf(titles: List<String?>, start: String, untitled: (Int) -> String): List<String> {
        if (titles.all { it == null }) return List(titles.size) { untitled(it + 1) }
        return titles.runningFold(start) { chapter, title -> title ?: chapter }.drop(1)
    }

    /** The parts to list, which are those where another chapter begins. */
    fun entriesOf(names: List<String>): List<IndexedValue<String>> =
        names.withIndex().filter { (index, name) -> index == 0 || name != names[index - 1] }
}
