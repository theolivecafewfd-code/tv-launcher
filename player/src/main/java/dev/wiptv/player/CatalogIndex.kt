package dev.wiptv.player

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

/** One film or series in the player's own title list. Never holds a stream address. */
data class IndexedTitle(
    val kind: VodKind,
    val id: Long,
    val name: String,
    val year: String?,
    val tmdb: Long?,
    val poster: String?,
    val extension: String?,
    val categoryId: String,
)

/**
 * The provider's films and series, kept on the TV in a small database and refreshed about once
 * a day, so the launcher can ask "do you have this title?" and search them without the player
 * downloading anything at that moment (see [CatalogProvider]). Names are stored with a matching
 * form ([normalise]) that drops language tags, years and quality labels. The live channels are
 * kept the same way, so the player's Search finds all three as you type.
 */
object CatalogIndex {
    private const val TAG = "CatalogIndex"
    private const val STALE_MS = 24 * 60 * 60 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var refreshing = false

    @Volatile
    private var helper: Helper? = null

    private fun db(context: Context): SQLiteDatabase =
        (helper ?: synchronized(this) { helper ?: Helper(context.applicationContext).also { helper = it } }).writableDatabase

    /** Whether the list is missing or a day old (cheap: no sign-in needed to ask). */
    fun isStale(context: Context): Boolean =
        System.currentTimeMillis() - context.getSharedPreferences("catalog-index", Context.MODE_PRIVATE).getLong("refreshed", 0) >= STALE_MS

    /** Starts a refresh in the background when the list (or the channels') is missing or a day old. */
    fun refreshIfStale(context: Context, login: Login) {
        if (refreshing) return
        val prefs = context.getSharedPreferences("catalog-index", Context.MODE_PRIVATE)
        val titlesStale = isStale(context)
        val channelsStale = System.currentTimeMillis() - prefs.getLong("channels_refreshed", 0) >= STALE_MS
        if (!titlesStale && !channelsStale) return
        refreshing = true
        scope.launch {
            // The channels first: a much shorter list. If it fails, the films and series still load.
            if (channelsStale) {
                try {
                    refreshChannels(context, login)
                    prefs.edit().putLong("channels_refreshed", System.currentTimeMillis()).apply()
                } catch (e: CancellationException) {
                    refreshing = false
                    throw e
                } catch (e: Throwable) {
                    Log.w(TAG, "Channels refresh failed", e)
                }
            }
            if (!titlesStale) {
                refreshing = false
                return@launch
            }
            try {
                for (kind in VodKind.entries) refresh(context, login, kind)
                prefs.edit().putLong("refreshed", System.currentTimeMillis()).remove("error").apply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Keep the last good list; the next open of the player or the launcher tries again.
                // The reason is kept for the launcher's status line (never a server address).
                Log.w(TAG, "Refresh failed", e)
                val reason = if (e is XtreamException) e.message else e.javaClass.simpleName
                prefs.edit().putString("error", reason ?: "unknown error").apply()
            } finally {
                refreshing = false
            }
        }
    }

    /** How the list stands, for the launcher's IPTV status line. */
    data class Status(val films: Int, val series: Int, val refreshed: Long, val refreshing: Boolean, val error: String?)

    fun status(context: Context): Status {
        val prefs = context.getSharedPreferences("catalog-index", Context.MODE_PRIVATE)
        fun count(kind: VodKind): Int =
            db(context).rawQuery("SELECT COUNT(*) FROM titles WHERE kind = ?", arrayOf(kind.name)).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        return Status(
            films = count(VodKind.MOVIE),
            series = count(VodKind.SERIES),
            refreshed = prefs.getLong("refreshed", 0),
            refreshing = refreshing,
            error = prefs.getString("error", null),
        )
    }

    /**
     * Replaces one kind's titles. If the download fails part-way, or the provider sends nothing
     * (an error reply, or an empty one, while we had titles), the old ones stay.
     */
    private fun refresh(context: Context, login: Login, kind: VodKind) {
        val db = db(context)
        val before = db.rawQuery("SELECT COUNT(*) FROM titles WHERE kind = ?", arrayOf(kind.name))
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        var added = 0
        db.beginTransaction()
        try {
            db.delete("titles", "kind = ?", arrayOf(kind.name))
            val insert = db.compileStatement(
                "INSERT OR REPLACE INTO titles (kind, id, name, norm, year, tmdb, poster, ext, category) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            )
            Xtream.forEachVod(login, kind) { t ->
                insert.clearBindings()
                insert.bindString(1, t.kind.name)
                insert.bindLong(2, t.id)
                insert.bindString(3, t.name)
                insert.bindString(4, normalise(t.name))
                (t.year ?: yearIn(t.name))?.let { insert.bindString(5, it) }
                t.tmdb?.let { insert.bindLong(6, it) }
                t.poster?.let { insert.bindString(7, it) }
                t.extension?.let { insert.bindString(8, it) }
                insert.bindString(9, t.categoryId)
                insert.executeInsert()
                added++
            }
            // Not committed, so the delete above is undone and the last good list stays.
            if (added == 0 && before > 0) throw XtreamException("The provider sent no ${kind.name.lowercase()} titles")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Replaces the channels, keeping the old ones if the download fails or comes back empty. */
    private fun refreshChannels(context: Context, login: Login) {
        val db = db(context)
        val before = db.rawQuery("SELECT COUNT(*) FROM channels", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        var added = 0
        db.beginTransaction()
        try {
            db.delete("channels", null, null)
            val insert = db.compileStatement(
                "INSERT OR REPLACE INTO channels (id, pos, num, name, norm, logo, category, guide, catchup) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            )
            Xtream.forEachChannel(login) { channel ->
                // "##### UK SPORTS #####": a heading in the provider's list, not a channel.
                if (channel.name.startsWith("##")) return@forEachChannel
                insert.clearBindings()
                insert.bindLong(1, channel.id)
                insert.bindLong(2, added.toLong())
                insert.bindLong(3, channel.number.toLong())
                insert.bindString(4, channel.name)
                insert.bindString(5, plain(channel.name))
                channel.logo?.let { insert.bindString(6, it) }
                insert.bindString(7, channel.groupId)
                channel.guideId?.let { insert.bindString(8, it) }
                insert.bindLong(9, if (channel.catchUp) 1 else 0)
                insert.executeInsert()
                added++
            }
            if (added == 0 && before > 0) throw XtreamException("The provider sent no channels")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * The provider's entry for a title the launcher shows: by TMDB id when the provider gives
     * one, otherwise by matching name and a year no more than one apart. With no year on either
     * side, only an unambiguous name counts.
     */
    fun match(context: Context, kind: VodKind, title: String, year: String?, tmdb: Long?): IndexedTitle? {
        val db = db(context)
        if (tmdb != null) {
            db.query("titles", COLUMNS, "kind = ? AND tmdb = ?", arrayOf(kind.name, tmdb.toString()), null, null, null, "1")
                .use { c -> if (c.moveToFirst()) return read(c) }
        }
        val norm = normalise(title)
        if (norm.isEmpty()) return null
        val candidates = db.query("titles", COLUMNS, "kind = ? AND norm = ?", arrayOf(kind.name, norm), null, null, null, "20")
            .use { c -> generateSequence { if (c.moveToNext()) read(c) else null }.toList() }
        val wanted = year?.toIntOrNull()
        if (wanted != null) {
            candidates.firstOrNull { it.year?.toIntOrNull() == wanted }?.let { return it }
            candidates.firstOrNull { it.year?.toIntOrNull()?.let { y -> kotlin.math.abs(y - wanted) <= 1 } == true }?.let { return it }
        }
        val undated = candidates.filter { it.year == null }
        return if (undated.size == 1 && candidates.size == 1) undated.first() else null
    }

    /**
     * Films and series (or just one [kind]) whose name has every word of [query], in any order:
     * names starting with it first, then names with it further in. Spaces and dashes don't matter
     * ("spiderman" finds Spider-Man), and a year narrows it ("dune 2021"). Titles only in the
     * categories you've [hidden] come last.
     */
    fun search(
        context: Context,
        query: String,
        limit: Int = 24,
        kind: VodKind? = null,
        hidden: Set<String> = emptySet(),
    ): List<IndexedTitle> {
        // Only letters, digits and spaces are left, so nothing in it means anything to LIKE.
        val norm = normalise(query)
        if (norm.length < 2) return emptyList()
        val args = mutableListOf<String>()
        val words = norm.split(' ').joinToString(" AND ") { word ->
            args += "%$word%"
            if (word.matches(YEAR)) {
                args += word
                "(norm LIKE ? OR year = ?)"
            } else "norm LIKE ?"
        }
        val joined = joinedMatch(norm, args)
        val only = if (kind == null) "" else {
            args += kind.name
            " AND kind = ?"
        }
        val found = db(context).rawQuery(
            "SELECT ${COLUMNS.joinToString()} FROM titles WHERE ($words$joined)$only " +
                "ORDER BY ${hiddenLast(hidden)}(norm LIKE ?) DESC, ((' ' || norm) LIKE ?) DESC, length(norm), name LIMIT ?",
            (args + listOf("$norm%", "% $norm%", (limit * 3).toString())).toTypedArray(),
        ).use { c -> generateSequence { if (c.moveToNext()) read(c) else null }.toList() }
        // Providers often list the same title several times (HD, 4K, other categories).
        return found.distinctBy { Triple(it.kind, normalise(it.name), it.year) }.take(limit)
    }

    /**
     * Live channels whose name has every word of [query], in any order: names with it at the start
     * of a word first, then in the provider's own order (so Sky Sports 1, 2, 3 stay together).
     * Channels in groups you've [hidden] come last.
     */
    fun searchChannels(context: Context, query: String, limit: Int = 30, hidden: Set<String> = emptySet()): List<Channel> {
        val norm = plain(query)
        if (norm.length < 2) return emptyList()
        val args = mutableListOf<String>()
        val words = norm.split(' ').joinToString(" AND ") { word ->
            args += "%$word%"
            "norm LIKE ?"
        }
        val joined = joinedMatch(norm, args)
        return db(context).rawQuery(
            "SELECT id, num, name, logo, category, guide, catchup FROM channels WHERE $words$joined " +
                "ORDER BY ${hiddenLast(hidden)}((' ' || norm) LIKE ?) DESC, pos LIMIT ?",
            (args + listOf("% $norm%", limit.toString())).toTypedArray(),
        ).use { c ->
            generateSequence {
                if (!c.moveToNext()) null else Channel(
                    id = c.getLong(0),
                    number = c.getInt(1),
                    name = c.getString(2),
                    logo = c.getString(3),
                    groupId = c.getString(4).orEmpty(),
                    guideId = c.getString(5),
                    catchUp = c.getInt(6) == 1,
                )
            }.toList()
        }
    }

    /**
     * The part of a search that ignores spaces, with its value added to [args]. Short words only
     * count at the start of a name: "star" would otherwise find "Mist arrives".
     */
    private fun joinedMatch(norm: String, args: MutableList<String>): String {
        val joined = norm.replace(" ", "")
        if (joined.length < 4) return ""
        args += if (joined.length >= 7) "%$joined%" else "$joined%"
        return " OR replace(norm, ' ', '') LIKE ?"
    }

    /** Sorts titles or channels in [hidden] categories after the rest (written in, as there can be hundreds). */
    private fun hiddenLast(hidden: Set<String>): String {
        val ids = hidden.filter { it.matches(SAFE_ID) }
        return if (ids.isEmpty()) "" else "(category IN (${ids.joinToString { "'$it'" }})), "
    }

    private val SAFE_ID = Regex("[A-Za-z0-9_-]+")
    private val YEAR = Regex("(19|20)\\d{2}")

    /**
     * The provider's newest films or series (Library's "New on your provider"): the highest ids,
     * which providers hand out in the order titles are added, with posters, one copy per name.
     */
    fun newest(context: Context, kind: VodKind, limit: Int = 20): List<IndexedTitle> =
        db(context).query("titles", COLUMNS, "kind = ? AND poster IS NOT NULL", arrayOf(kind.name), null, null, "id DESC", "${limit * 3}")
            .use { c -> generateSequence { if (c.moveToNext()) read(c) else null }.toList() }
            .distinctBy { normalise(it.name) }
            .take(limit)

    /** A random film or series with a poster, for the header's Surprise me; null if the list is empty. */
    fun random(context: Context): IndexedTitle? =
        db(context).rawQuery("SELECT ${COLUMNS.joinToString()} FROM titles WHERE poster IS NOT NULL ORDER BY RANDOM() LIMIT 1", null)
            .use { c -> if (c.moveToFirst()) read(c) else null }

    /**
     * "More like this" for a details page: other titles with posters from the same provider
     * category, in a random order, without repeats of the same name (HD, 4K copies).
     */
    fun similar(context: Context, kind: VodKind, id: Long, categoryId: String?, name: String, limit: Int = 12): List<IndexedTitle> {
        val category = categoryId?.ifBlank { null } ?: find(context, kind, id)?.categoryId?.ifBlank { null } ?: return emptyList()
        val own = normalise(name)
        return db(context).rawQuery(
            "SELECT ${COLUMNS.joinToString()} FROM titles WHERE kind = ? AND category = ? AND id != ? AND poster IS NOT NULL " +
                "ORDER BY RANDOM() LIMIT ?",
            arrayOf(kind.name, category, id.toString(), (limit * 3).toString()),
        ).use { c -> generateSequence { if (c.moveToNext()) read(c) else null }.toList() }
            .filter { normalise(it.name) != own }
            .distinctBy { normalise(it.name) }
            .take(limit)
    }

    /** One title by its provider id, for opening it from the launcher. */
    fun find(context: Context, kind: VodKind, id: Long): IndexedTitle? =
        db(context).query("titles", COLUMNS, "kind = ? AND id = ?", arrayOf(kind.name, id.toString()), null, null, null, "1")
            .use { c -> if (c.moveToFirst()) read(c) else null }

    /**
     * A name in the form used for matching: no language tag ("EN - ", "|UK|"), year, quality
     * label or punctuation, lower case, accents removed, and no leading "the".
     */
    fun normalise(name: String): String {
        var s = name
        s = s.replace(Regex("""[(\[]\s*(19|20)\d{2}\s*[)\]]"""), " ")
        s = s.replace(Regex("""\s[-–|]\s*(19|20)\d{2}\s*$"""), " ")
        s = s.replace(Regex("""^\s*(\|[^|]*\||\[[^\]]*])\s*"""), "")
        s = s.replace(Regex("""^\s*[A-Z]{2,3}\s*[-:|]\s+"""), "")
        s = s.lowercase(Locale.ROOT)
        s = s.replace(Regex("""\b(4k|uhd|fhd|hd|sd|multi[- ]?sub|multi[- ]?audio)\b"""), " ")
        return plain(s).removePrefix("the ")
    }

    /** Lower case, "&" as "and", accents removed, and one space for anything else between words. */
    private fun plain(text: String): String {
        val s = text.lowercase(Locale.ROOT).replace("&", " and ")
        return Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    /** A year at the end of a name, as in "Predator (1987)" or "Predator - 1987". */
    private fun yearIn(name: String): String? =
        Regex("""(?:[(\[]\s*|\s[-–|]\s*)((?:19|20)\d{2})\s*[)\]]?\s*$""").find(name)?.groupValues?.get(1)

    private val COLUMNS = arrayOf("kind", "id", "name", "year", "tmdb", "poster", "ext", "category")

    private fun read(c: Cursor) = IndexedTitle(
        kind = VodKind.valueOf(c.getString(0)),
        id = c.getLong(1),
        name = c.getString(2),
        year = c.getString(3),
        tmdb = if (c.isNull(4)) null else c.getLong(4),
        poster = c.getString(5),
        extension = c.getString(6),
        categoryId = c.getString(7) ?: "",
    )

    private class Helper(context: Context) : SQLiteOpenHelper(context, "catalogue.db", null, 2) {
        init {
            // Lets the launcher's lookups read while a refresh is writing.
            setWriteAheadLoggingEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE titles (kind TEXT NOT NULL, id INTEGER NOT NULL, name TEXT NOT NULL, norm TEXT NOT NULL, " +
                    "year TEXT, tmdb INTEGER, poster TEXT, ext TEXT, category TEXT, PRIMARY KEY (kind, id))",
            )
            db.execSQL("CREATE INDEX titles_norm ON titles (norm)")
            db.execSQL("CREATE INDEX titles_tmdb ON titles (kind, tmdb)")
            createChannels(db)
        }

        private fun createChannels(db: SQLiteDatabase) = db.execSQL(
            "CREATE TABLE channels (id INTEGER PRIMARY KEY, pos INTEGER NOT NULL, num INTEGER NOT NULL, name TEXT NOT NULL, " +
                "norm TEXT NOT NULL, logo TEXT, category TEXT, guide TEXT, catchup INTEGER NOT NULL)",
        )

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Version 2 added the channels; the films and series already listed stay.
            createChannels(db)
        }
    }
}
