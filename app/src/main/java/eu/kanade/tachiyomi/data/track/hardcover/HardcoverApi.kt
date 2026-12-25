package eu.kanade.tachiyomi.data.track.hardcover

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.network.okHttpClient
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.dataOrElse
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.Dispatchers
import mihon.graphql.hardcover.HardcoverAddBookMutation
import mihon.graphql.hardcover.HardcoverAddReadMutation
import mihon.graphql.hardcover.HardcoverDeleteBookMutation
import mihon.graphql.hardcover.HardcoverGetBooksQuery
import mihon.graphql.hardcover.HardcoverGetCurrentUserQuery
import mihon.graphql.hardcover.HardcoverGetLibraryBookQuery
import mihon.graphql.hardcover.HardcoverSearchBooksQuery
import mihon.graphql.hardcover.HardcoverUpdateBookMutation
import mihon.graphql.hardcover.HardcoverUpdateReadMutation
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class HardcoverApi(
    private val trackerId: Long,
    client: OkHttpClient,
    interceptor: Interceptor,
    serverUrl: String = "https://api.hardcover.app/v1/graphql",
) {

    private val graphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl(serverUrl)
            .okHttpClient(
                client.newBuilder()
                    .addInterceptor(interceptor)
                    // 60 a minute, of which 10 at once
                    .rateLimit(permits = 10, period = 10.seconds)
                    .build(),
            )
            .dispatcher(Dispatchers.IO)
            .httpExposeErrorBody(true)
            .build()
    }

    /** @return the id and the name of the user. */
    suspend fun getCurrentUser(): Pair<Int, String> {
        val user = graphQlClient.query(HardcoverGetCurrentUserQuery()).execute()
            .dataOrThrow("get the user").me.firstOrNull()
            ?: throw IOException("Hardcover: no user for this login")
        return user.id to (user.username ?: user.id.toString())
    }

    suspend fun search(query: String): List<TrackSearch> {
        val result = graphQlClient.query(HardcoverSearchBooksQuery(query)).execute()
            .dataOrThrow("search").search
        result?.error?.let { throw IOException("Hardcover: $it") }
        val ids = result?.ids.orEmpty().filterNotNull()
        if (ids.isEmpty()) return emptyList()

        val books = getBooks(ids).associateBy { it.remote_id }
        return ids.mapNotNull { books[it.toLong()] }
    }

    suspend fun getBooks(ids: List<Int>): List<TrackSearch> =
        graphQlClient.query(HardcoverGetBooksQuery(ids)).execute()
            .dataOrThrow("get books").books.map { it.toTrackSearch() }

    suspend fun findLibraryBook(bookId: Long): HardcoverBook? =
        graphQlClient.query(HardcoverGetLibraryBookQuery(bookId.toInt())).execute()
            .dataOrThrow("find the book").me.firstOrNull()?.user_books?.firstOrNull()
            ?.let(HardcoverBook::from)

    suspend fun addBook(bookId: Long, status: Long) {
        val result = graphQlClient.mutation(HardcoverAddBookMutation(bookId.toInt(), status.toInt())).execute()
            .dataOrThrow("add the book").insert_user_book
        checkChanged(result?.id, result?.error)
    }

    suspend fun updateBook(id: Int, status: Long, rating: Double?) {
        val mutation = HardcoverUpdateBookMutation(id, status.toInt(), Optional.present(rating))
        val result = graphQlClient.mutation(mutation).execute()
            .dataOrThrow("update the book").update_user_book
        checkChanged(result?.id, result?.error)
    }

    suspend fun deleteBook(id: Long) {
        val result = graphQlClient.mutation(HardcoverDeleteBookMutation(id.toInt())).execute()
            .dataOrThrow("delete the book").delete_user_book
        checkChanged(result?.id, error = null)
    }

    suspend fun addRead(bookId: Int, pages: Int, startedAt: String?, finishedAt: String?) {
        val mutation = HardcoverAddReadMutation(
            user_book_id = bookId,
            progress_pages = pages,
            started_at = Optional.present(startedAt),
            finished_at = Optional.present(finishedAt),
        )
        val result = graphQlClient.mutation(mutation).execute()
            .dataOrThrow("save the progress").insert_user_book_read
        checkChanged(result?.id, result?.error)
    }

    suspend fun updateRead(id: Int, pages: Int, startedAt: String?, finishedAt: String?) {
        val mutation = HardcoverUpdateReadMutation(
            id = id,
            progress_pages = pages,
            started_at = Optional.present(startedAt),
            finished_at = Optional.present(finishedAt),
        )
        val result = graphQlClient.mutation(mutation).execute()
            .dataOrThrow("save the progress").update_user_book_read
        checkChanged(result?.id, result?.error)
    }

    private fun checkChanged(id: Int?, error: String?) {
        if (error != null) throw IOException("Hardcover: $error")
        if (id == null) throw IOException("Hardcover: nothing was changed")
    }

    private fun <D : Operation.Data> ApolloResponse<D>.dataOrThrow(action: String): D {
        val message = "Hardcover: could not $action"
        return dataOrElse(errorLog = message, default = { throw IOException(message) }) { it }
    }

    private fun HardcoverGetBooksQuery.Book.toTrackSearch(): TrackSearch = TrackSearch.create(trackerId).also {
        it.remote_id = id.toLong()
        it.title = title.orEmpty()
        it.total_chapters = pages?.toLong() ?: 0
        it.cover_url = image?.url.orEmpty()
        it.summary = description.orEmpty()
        it.tracking_url = HardcoverBook.bookUrl(slug ?: id.toString())
        it.start_date = release_year?.toString().orEmpty()
        // Translators, narrators and such have what they did written with their name
        it.authors = contributions
            .filter { contribution ->
                contribution.contribution.isNullOrEmpty() || contribution.contribution == "Author"
            }
            .mapNotNull { contribution -> contribution.author?.name }
    }
}
