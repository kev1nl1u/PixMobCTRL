package `in`.lkev.irsender

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy
import com.google.gson.reflect.TypeToken
import `in`.lkev.pixmob.Cue
import `in`.lkev.pixmob.Show
import `in`.lkev.pixmob.ShowSpec
import java.io.File

/**
 * Shows bundled in assets/shows plus the ones recorded or imported into files/shows, which win
 * for the same song. Each file holds a JSON list of shows in [ShowSpec] format.
 */
class ShowLibrary(private val context: Context) {
    /** [map] keeps the fields the player ignores (album, year…) for saving back; [saved] ones were recorded or imported. */
    class Entry(val map: Map<String, Any?>, val show: Show, val saved: Boolean = false) {
        override fun toString() = name(show.artist, show.title)
    }

    private val gson = GsonBuilder()
        .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
        .disableHtmlEscaping()
        .create()
    private val listType = object : TypeToken<List<Map<String, Any?>>>() {}.type
    private val mapType = object : TypeToken<Map<String, Any?>>() {}.type
    private val dir = File(context.filesDir, "shows")

    var entries = emptyList<Entry>()
        private set

    /** Reloads every file; returns the errors of those that do not parse. */
    fun load(): List<String> {
        val errors = mutableListOf<String>()
        fun read(name: String, saved: Boolean, text: () -> String) = runCatching { parse(text(), saved) }
            .onFailure { errors += "$name: ${it.localizedMessage ?: it}" }
            .getOrDefault(emptyList())

        val bundled = context.assets.list("shows").orEmpty().sorted().flatMap { name ->
            read(name, false) { context.assets.open("shows/$name").bufferedReader().use { it.readText() } }
        }
        val saved = dir.listFiles().orEmpty().sortedBy { it.name }.flatMap { file -> read(file.name, true, file::readText) }
        entries = (bundled + saved).associateBy { key(it.show.title, it.show.artist) }.values.sortedBy { it.toString().lowercase() }
        return errors
    }

    /** The show for a track as music apps name it: "Viva La Vida" by "Coldplay, BTS" finds Coldplay's "Viva la Vida". */
    fun find(title: String?, artist: String?): Entry? {
        val t = normalize(title ?: return null)
        return entries.firstOrNull { normalize(it.show.title) == t && artist.orEmpty().contains(it.show.artist, ignoreCase = true) }
    }

    /** Saves [cues] as the show of [title] by [artist], with the other fields of [base]. */
    fun save(base: Entry?, title: String, artist: String, bpm: Int, cues: List<Cue>, durationMs: Long? = null): Entry {
        val fresh = buildMap {
            put("title", title)
            put("artist", artist)
            durationMs?.let { put("duration", ShowSpec.time(it)) }
            put("bpm", bpm)
        }
        val map = LinkedHashMap(base?.map ?: fresh)
        map["cues"] = cues.sortedBy { it.atMs }.map(ShowSpec::toMap)
        write(map)
        load()
        return entries.first { key(it.show.title, it.show.artist) == key(title, artist) }
    }

    /** Adds the shows in [text], a list of shows or a single one. Nothing is saved unless all parse. */
    fun import(text: String): List<Entry> {
        val shows = parse(text)
        shows.forEach { write(it.map) }
        load()
        return shows.mapNotNull { s -> entries.firstOrNull { key(it.show.title, it.show.artist) == key(s.show.title, s.show.artist) } }
    }

    /**
     * Makes [entry] the show of [title] by [artist], as the music app names the song: a recorded or
     * imported show moves there, a bundled one is copied.
     */
    fun link(entry: Entry, title: String, artist: String): Entry {
        if (entry.saved) file(entry).delete()
        write(LinkedHashMap(entry.map).apply {
            put("title", title)
            put("artist", artist)
        })
        load()
        return entries.first { key(it.show.title, it.show.artist) == key(title, artist) }
    }

    /** One cue per line, so the file reads well in an editor. */
    fun json(entry: Entry): String = entry.map.entries.joinToString(",\n", "[\n  {\n", "\n  }\n]\n") { (k, v) ->
        val value = if (k == "cues" && v is List<*>) {
            v.joinToString(",\n", "[\n", "\n    ]") { "      " + gson.toJson(it) }
        } else {
            gson.toJson(v)
        }
        "    ${gson.toJson(k)}: $value"
    }

    private fun parse(text: String, saved: Boolean = true): List<Entry> {
        val maps: List<Map<String, Any?>> =
            if (text.trimStart().startsWith("{")) listOf(gson.fromJson(text, mapType)) else gson.fromJson(text, listType)
        return maps.map { Entry(it, ShowSpec.fromMap(it), saved) }
    }

    private fun write(map: Map<String, Any?>) {
        val entry = Entry(map, ShowSpec.fromMap(map))
        dir.mkdirs()
        file(entry).writeText(json(entry))
    }

    private fun file(entry: Entry) = File(dir, entry.toString().replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".json")

    private companion object {
        fun name(artist: String, title: String) = if (artist.isEmpty()) title else "$artist - $title"

        fun key(title: String, artist: String) = normalize(title) + "\n" + artist.lowercase()

        /** Lowercase, without "(Live)", "[2023 Remaster]" or " - Remastered". */
        fun normalize(title: String) = title.lowercase()
            .replace(Regex("\\(.*?\\)|\\[.*?]"), "")
            .substringBefore(" - ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
