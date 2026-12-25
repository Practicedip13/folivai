package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.InputStream

class ArchiveReader(pfd: ParcelFileDescriptor) : Closeable {
    private val size = pfd.statSize
    private val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = ArchiveInputStream(address, size).use {
        block(generateSequence { it.getNextEntry() })
    }

    fun getInputStream(entryName: String): InputStream? {
        val archive = ArchiveInputStream(address, size)
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    /** Goes through the archive once, where [getInputStream] looks for its entry from the start every time. */
    fun readEach(entryNames: Set<String>, block: (name: String, bytes: ByteArray) -> Unit) {
        ArchiveInputStream(address, size).use { archive ->
            var remaining = entryNames.size
            while (remaining > 0) {
                val name = archive.getNextEntry()?.name ?: break
                if (name !in entryNames) continue
                block(name, archive.readBytes())
                remaining--
            }
        }
    }

    override fun close() {
        Os.munmap(address, size)
    }
}
