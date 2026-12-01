package dev.wiptv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What the player has already loaded from the provider, kept while it runs so switching between
 * Live TV, Movies and TV Shows doesn't download it all again: the categories, each category's
 * titles and films' details, Live TV's groups and their channels. One copy per account (so another
 * sign-in starts afresh), cleared after an hour so new titles turn up. Playback is never kept:
 * leaving Live TV still stops its stream.
 *
 * Movies' and TV Shows' categories and titles are also saved on the TV ([SavedCatalog]), so they
 * show straight away the next time too, and are checked with the provider quietly once they're a
 * few hours old.
 */
class SessionCache private constructor(private val login: Login) {
    var categories by mutableStateOf<List<Group>?>(null)
    val items = mutableStateMapOf<String, List<VodItem>>()
    val details = mutableStateMapOf<Long, MovieDetails>()
    var liveGroups: List<Group>? = null
    val channels = mutableStateMapOf<String, List<Channel>>()
    private var started = System.currentTimeMillis()

    /** What's been checked with the provider this time round, or was saved recently enough. */
    private val upToDate = mutableSetOf<String>()

    /**
     * Fills [categories]: the saved copy first, then the provider's if the saved one is old or
     * missing (or [force], for Try again). Throws only if there's nothing to show at all.
     */
    suspend fun loadCategories(context: Context, kind: VodKind, force: Boolean = false) {
        if (categories == null) {
            SavedCatalog.categories(context, login, kind)?.let { saved ->
                if (categories == null) categories = saved.value
                if (saved.fresh) upToDate += CATEGORIES
            }
        }
        if (!force && CATEGORIES in upToDate) return
        val latest = try {
            Xtream.vodCategories(login, kind)
        } catch (e: Exception) {
            // A saved copy is on screen: keep it rather than say something went wrong.
            if (e is kotlinx.coroutines.CancellationException || categories == null) throw e
            return
        }
        upToDate += CATEGORIES
        if (latest != categories) categories = latest
        SavedCatalog.saveCategories(context, login, kind, latest)
    }

    /** The same for one category's titles in [items]. */
    suspend fun loadItems(context: Context, kind: VodKind, categoryId: String, force: Boolean = false) {
        val key = "items:$categoryId"
        if (items[categoryId] == null) {
            SavedCatalog.items(context, login, kind, categoryId)?.let { saved ->
                if (items[categoryId] == null) items[categoryId] = saved.value
                if (saved.fresh) upToDate += key
            }
        }
        if (!force && key in upToDate) return
        val latest = try {
            Xtream.vodItems(login, kind, categoryId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || items[categoryId] == null) throw e
            return
        }
        upToDate += key
        if (latest != items[categoryId]) items[categoryId] = latest
        SavedCatalog.saveItems(context, login, kind, categoryId, latest)
    }

    companion object {
        private const val KEEP_MS = 60 * 60_000L
        private const val CATEGORIES = "categories"
        private val caches = mutableMapOf<String, SessionCache>()

        /** The copy for [login] and [section] ("MOVIE", "SERIES" or "LIVE"), fresh if it was stale. */
        fun of(login: Login, section: String): SessionCache {
            val key = "${login.server}|${login.username}|$section"
            val existing = caches[key]
            if (existing != null && System.currentTimeMillis() - existing.started < KEEP_MS) return existing
            return SessionCache(login).also { caches[key] = it }
        }
    }
}
