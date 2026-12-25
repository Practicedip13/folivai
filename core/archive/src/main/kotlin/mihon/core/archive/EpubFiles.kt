package mihon.core.archive

import java.io.InputStream

/** The files in an epub, by their path in it. */
interface EpubFiles {

    fun open(path: String): InputStream?

    /** Gives [block] the contents of every file in [paths] that exists, in the order they are stored. */
    fun readEach(paths: Set<String>, block: (path: String, bytes: ByteArray) -> Unit)
}
