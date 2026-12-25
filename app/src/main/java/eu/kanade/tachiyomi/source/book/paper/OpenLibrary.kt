package eu.kanade.tachiyomi.source.book.paper

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The public book catalogue of the Internet Archive, https://openlibrary.org/developers/api. */
@Inject
@SingleIn(AppScope::class)
class OpenLibrary(
    private val networkHelper: NetworkHelper,
    private val json: Json,
) {

    suspend fun search(query: String, subject: String?, page: Int): OpenLibraryPage {
        val terms = listOfNotNull(query.asQuery(), subject?.let { "subject:\"$it\"" }).joinToString(" ")
        val url = "$URL/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", terms)
            .addQueryParameter("fields", FIELDS)
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .addQueryParameter("page", page.toString())
            // What people keep on their shelves, since a subject on its own has no best match
            .apply { if (query.isBlank()) addQueryParameter("sort", "readinglog") }
            .build()
        return get<OpenLibraryPage>(url)
    }

    suspend fun find(key: String): OpenLibraryBook? {
        val url = "$URL/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", "key:\"$key\"")
            .addQueryParameter("fields", FIELDS)
            .addQueryParameter("limit", "1")
            .build()
        return get<OpenLibraryPage>(url).docs.firstOrNull()
    }

    /** The books that have an edition with one of [isbns], by that number. */
    suspend fun findByIsbn(isbns: List<String>): Map<String, OpenLibraryBook> {
        val url = "$URL/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", isbns.joinToString(" OR ", "isbn:(", ")"))
            .addQueryParameter("fields", "$FIELDS,isbn")
            .addQueryParameter("limit", "100")
            .build()
        val books = get<OpenLibraryPage>(url).docs
            // Some books are in it twice, and the one with more editions is the one people keep up
            .sortedByDescending { it.isbns.size }
        return isbns.mapNotNull { isbn -> books.find { isbn in it.isbns }?.let { isbn to it } }.toMap()
    }

    suspend fun getDescription(key: String): String? =
        get<OpenLibraryWork>("$URL$key.json".toHttpUrl()).descriptionText

    private suspend inline fun <reified T> get(url: HttpUrl): T =
        networkHelper.client.newCall(GET(url)).awaitSuccess().use { json.decodeFromString(it.body.string()) }

    companion object {
        const val URL = "https://openlibrary.org"
        const val PAGE_SIZE = 30
        private const val FIELDS =
            "key,title,subtitle,author_name,cover_i,number_of_pages_median,first_publish_year,subject," +
                "ratings_average,ratings_count"

        private val ISBN = Regex("(97[89])?\\d{9}[\\dX]")

        /** Marks are the vowels of many scripts. */
        private val NOT_IN_WORDS = Regex("[^\\p{L}\\p{M}\\p{N}'’]+")

        /** A number from the back of a book finds that book. Characters with a meaning in a search are left out. */
        internal fun String.asQuery(): String? {
            val isbn = filterNot { it == '-' || it == ' ' }.uppercase()
            if (ISBN.matches(isbn)) return "isbn:$isbn"
            return replace(NOT_IN_WORDS, " ").trim().ifEmpty { null }
        }
    }
}

@Serializable
data class OpenLibraryPage(
    val numFound: Int = 0,
    val docs: List<OpenLibraryBook> = emptyList(),
)

@Serializable
data class OpenLibraryBook(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    @SerialName("author_name") val authors: List<String> = emptyList(),
    @SerialName("cover_i") val cover: Long? = null,
    @SerialName("number_of_pages_median") val pages: Int? = null,
    @SerialName("first_publish_year") val year: Int? = null,
    @SerialName("subject") val subjects: List<String> = emptyList(),
    @SerialName("ratings_average") val rating: Double? = null,
    @SerialName("ratings_count") val ratings: Int? = null,
    @SerialName("isbn") val isbns: List<String> = emptyList(),
) {
    val coverUrl: String? get() = cover?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }

    /** Subjects are typed in by hand and by libraries, so most of them are of no use to a reader. */
    val genres: List<String>
        get() = subjects
            .filter { it.length <= MAX_GENRE_LENGTH && it.none { char -> char in "/:,()=." } }
            .map { it.trim().replaceFirstChar(Char::uppercase) }
            .distinctBy { it.lowercase() }
            .take(MAX_GENRES)
}

@Serializable
private data class OpenLibraryWork(val description: JsonElement? = null) {
    /** It is either the text, or an object around it. */
    val descriptionText: String?
        get() = when (description) {
            is JsonPrimitive -> description.contentOrNull
            is JsonObject -> (description["value"] as? JsonPrimitive)?.contentOrNull
            else -> null
        }
            // What follows this line are links to other editions
            ?.substringBefore("\n----------")
            ?.trim()
            ?.ifEmpty { null }
}

private const val MAX_GENRE_LENGTH = 28
private const val MAX_GENRES = 8
