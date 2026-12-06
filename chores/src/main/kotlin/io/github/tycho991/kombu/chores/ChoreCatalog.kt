package io.github.tycho991.kombu.chores

import java.text.Collator
import java.util.Locale

/** The language of a [ChoreCatalog]. */
public enum class ChoreLanguage(
    /** The language's locale, for comparing and sorting names. */
    public val locale: Locale,
    /** The name of the language's catalog file, a resource next to this class. */
    internal val fileName: String,
) {
    /** German. */
    GERMAN(Locale.GERMAN, "de.txt"),

    /** English, also used for every language without its own catalog. */
    ENGLISH(Locale.ENGLISH, "en.txt"),
    ;

    /** Choosing the catalog for the app language. */
    public companion object {
        /** The catalog language for the app language [locale]: German for German, English for every other one. */
        public fun of(locale: Locale): ChoreLanguage =
            if (locale.language == Locale.GERMAN.language) GERMAN else ENGLISH
    }
}

/** One chore of the starter catalog. */
public data class CatalogChore(
    /** The chore's name, unique in its catalog. */
    public val name: String,
    /** The name of the chore's room. */
    public val room: String,
    /** How often the chore is to be done. */
    public val interval: ChoreInterval,
    /** How much work the chore is. */
    public val effort: Effort,
)

/** One room of the starter catalog with its chores, in the catalog's order. */
public data class CatalogRoom(
    /** The room's name. */
    public val name: String,
    /** The room's chores. */
    public val chores: List<CatalogChore>,
)

/**
 * Kombu's own starter catalog of rooms and chores in one [language] (spec chore-catalog, design D11).
 *
 * A catalog file has a header `[Room]` per room and a line `name | interval | effort` per chore, such as
 * `Wipe the hob | P3D | 1`; empty lines and lines starting with `#` are skipped.
 */
public class ChoreCatalog internal constructor(
    /** The language of this catalog. */
    public val language: ChoreLanguage,
    /** The rooms in the order of the catalog file. */
    public val rooms: List<CatalogRoom>,
) {
    /** Every chore of the catalog, room by room. */
    public val chores: List<CatalogChore> = rooms.flatMap { it.chores }

    private val collator: Collator = Collator.getInstance(language.locale).apply { strength = Collator.SECONDARY }

    /**
     * The catalog chores matching [typed] (spec chore-catalog "Finding a catalog chore"): every typed word starts
     * one of the chore name's words, ignoring case. Chores whose name is among [existing], ignoring case, are left
     * out. The result is sorted by name; it is empty when nothing but spaces is typed.
     */
    public fun find(typed: String, existing: Collection<String> = emptyList()): List<CatalogChore> {
        val wanted = words(typed)
        if (wanted.isEmpty()) return emptyList()
        val used = existing.map(::normalized).toSet()
        return chores
            .filter { normalized(it.name) !in used }
            .filter { chore -> words(chore.name).let { names -> wanted.all { w -> names.any { it.startsWith(w) } } } }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    /** Loading a catalog. */
    public companion object {
        /** Loads the catalog of [language] from the module's resources. */
        public fun load(language: ChoreLanguage): ChoreCatalog {
            val stream = checkNotNull(ChoreCatalog::class.java.getResourceAsStream(language.fileName)) {
                "Missing catalog file ${language.fileName}"
            }
            return parse(language, stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }

        /** Reads a catalog file; throws [IllegalArgumentException] naming the line of the first error. */
        internal fun parse(language: ChoreLanguage, text: String): ChoreCatalog {
            val file = CatalogFile()
            text.lines().forEachIndexed(file::read)
            return ChoreCatalog(language, file.finish())
        }
    }
}

/** The state while reading a catalog file line by line. */
private class CatalogFile {
    private val rooms = mutableListOf<Pair<String, MutableList<CatalogChore>>>()
    private val names = mutableSetOf<String>()

    fun read(index: Int, raw: String) {
        val line = raw.trim()
        val number = index + 1
        when {
            line.isEmpty() || line.startsWith("#") -> Unit
            line.startsWith("[") -> room(number, line)
            else -> chore(number, line)
        }
    }

    private fun room(number: Int, line: String) {
        val name = requireNotNull(HEADER.matchEntire(line)) { "Line $number: malformed room header" }.groupValues[1]
        require(rooms.none { normalized(it.first) == normalized(name) }) { "Line $number: room $name twice" }
        rooms += name.trim() to mutableListOf()
    }

    private fun chore(number: Int, line: String) {
        val (room, chores) = requireNotNull(rooms.lastOrNull()) { "Line $number: chore before the first room" }
        val parts = line.split('|').map { it.trim() }
        require(parts.size == FIELDS) { "Line $number: expected name | interval | effort" }
        val (name, intervalText, effortText) = parts
        require(name.isNotEmpty()) { "Line $number: empty name" }
        require(names.add(normalized(name))) { "Line $number: chore $name twice" }
        val interval = requireNotNull(ChoreInterval.parse(intervalText)) { "Line $number: bad interval" }
        val effort = requireNotNull(Effort.entries.firstOrNull { it.format() == effortText }) {
            "Line $number: bad effort"
        }
        chores += CatalogChore(name, room, interval, effort)
    }

    fun finish(): List<CatalogRoom> {
        require(rooms.isNotEmpty()) { "The catalog has no room" }
        rooms.forEach { (name, chores) -> require(chores.isNotEmpty()) { "Room $name has no chore" } }
        return rooms.map { (name, chores) -> CatalogRoom(name, chores.toList()) }
    }

    private companion object {
        val HEADER = Regex("""\[([^\]]*\S[^\]]*)]""")
        const val FIELDS = 3
    }
}

private val WORD_SEPARATOR = Regex("""[^\p{L}\p{N}]+""")

/** [name] trimmed and in lower case, as names are compared. */
private fun normalized(name: String): String = name.trim().lowercase(Locale.ROOT)

/** The words of [name], normalized. */
private fun words(name: String): List<String> = normalized(name).split(WORD_SEPARATOR).filter { it.isNotEmpty() }
