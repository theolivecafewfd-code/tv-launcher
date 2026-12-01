package dev.wiptv.player

import android.content.Context
import android.util.JsonReader
import android.util.JsonWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Movies and TV Shows saved on the TV: the categories and each category's titles, so opening them
 * (or My Page) shows the posters straight away instead of waiting for the provider. Each copy says
 * when it was saved; one older than [FRESH_MS] is still shown but checked again in the background.
 *
 * Kept in the app's cache folder (Android may clear it when the TV is short of space), under a
 * hash of the account so no server or username appears in a file name. Only catalogue details are
 * written: never the password or a stream address.
 */
internal object SavedCatalog {
    /** How long a saved copy counts as up to date before it's quietly checked again. */
    const val FRESH_MS = 3 * 60 * 60_000L
    private const val FORMAT = 1

    class Saved<T>(val value: T, private val savedAt: Long) {
        val fresh: Boolean get() = System.currentTimeMillis() - savedAt in 0 until FRESH_MS
    }

    suspend fun categories(context: Context, login: Login, kind: VodKind): Saved<List<Group>>? =
        read(categoriesFile(context, login, kind)) { reader ->
            val list = mutableListOf<Group>()
            reader.beginArray()
            while (reader.hasNext()) {
                var id: String? = null
                var name: String? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "id" -> id = reader.nextString()
                        "name" -> name = reader.nextString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (id != null && name != null) list += Group(id, name)
            }
            reader.endArray()
            list
        }

    suspend fun saveCategories(context: Context, login: Login, kind: VodKind, groups: List<Group>) =
        write(categoriesFile(context, login, kind)) { writer ->
            writer.beginArray()
            for (group in groups) {
                writer.beginObject().name("id").value(group.id).name("name").value(group.name).endObject()
            }
            writer.endArray()
        }

    suspend fun items(context: Context, login: Login, kind: VodKind, categoryId: String): Saved<List<VodItem>>? =
        read(itemsFile(context, login, kind, categoryId)) { reader ->
            val list = mutableListOf<VodItem>()
            reader.beginArray()
            while (reader.hasNext()) readItem(reader, kind, categoryId)?.let { list += it }
            reader.endArray()
            list
        }

    suspend fun saveItems(context: Context, login: Login, kind: VodKind, categoryId: String, items: List<VodItem>) =
        write(itemsFile(context, login, kind, categoryId)) { writer ->
            writer.beginArray()
            for (item in items) {
                writer.beginObject()
                writer.name("id").value(item.id)
                writer.name("n").value(item.name)
                item.poster?.let { writer.name("p").value(it) }
                item.rating?.takeIf { it.isFinite() }?.let { writer.name("r").value(it) }
                item.extension?.let { writer.name("e").value(it) }
                item.plot?.let { writer.name("pl").value(it) }
                item.backdrop?.let { writer.name("b").value(it) }
                item.year?.let { writer.name("y").value(it) }
                writer.endObject()
            }
            writer.endArray()
        }

    private fun readItem(reader: JsonReader, kind: VodKind, categoryId: String): VodItem? {
        var id: Long? = null
        var name: String? = null
        var poster: String? = null
        var rating: Double? = null
        var extension: String? = null
        var plot: String? = null
        var backdrop: String? = null
        var year: String? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextLong()
                "n" -> name = reader.nextString()
                "p" -> poster = reader.nextString()
                "r" -> rating = reader.nextDouble()
                "e" -> extension = reader.nextString()
                "pl" -> plot = reader.nextString()
                "b" -> backdrop = reader.nextString()
                "y" -> year = reader.nextString()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return VodItem(
            kind = kind,
            id = id ?: return null,
            name = name ?: return null,
            poster = poster,
            categoryId = categoryId,
            rating = rating,
            extension = extension,
            plot = plot,
            backdrop = backdrop,
            year = year,
        )
    }

    private fun folder(context: Context, login: Login, kind: VodKind): File =
        File(context.cacheDir, "catalogue/${hash("${login.server}|${login.username}")}/${kind.name.lowercase()}")

    private fun categoriesFile(context: Context, login: Login, kind: VodKind) =
        File(folder(context, login, kind), "categories.json")

    private fun itemsFile(context: Context, login: Login, kind: VodKind, categoryId: String): File {
        val safe = categoryId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,40}")) } ?: hash(categoryId)
        return File(folder(context, login, kind), "items-$safe.json")
    }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    /** The saved copy in [file], or null if there isn't one or it can't be read. */
    private suspend fun <T> read(file: File, body: (JsonReader) -> T): Saved<T>? = withContext(Dispatchers.IO) {
        try {
            if (!file.isFile) return@withContext null
            JsonReader(file.bufferedReader()).use { reader ->
                var format = 0
                var savedAt = 0L
                var value: T? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "format" -> format = reader.nextInt()
                        "saved" -> savedAt = reader.nextLong()
                        "list" -> if (format == FORMAT) value = body(reader) else reader.skipValue()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                value?.let { Saved(it, savedAt) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    /** Saves a copy to [file], replacing the old one only once the new one is complete. */
    private suspend fun write(file: File, body: (JsonWriter) -> Unit) = withContext(Dispatchers.IO) {
        val part = File(file.parentFile, file.name + ".part")
        try {
            file.parentFile?.mkdirs()
            JsonWriter(part.bufferedWriter()).use { writer ->
                writer.beginObject()
                writer.name("format").value(FORMAT.toLong())
                writer.name("saved").value(System.currentTimeMillis())
                writer.name("list")
                body(writer)
                writer.endObject()
            }
            if (!part.renameTo(file)) part.delete()
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: Exception) {
            part.delete()
        }
    }
}
