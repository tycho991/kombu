package io.github.tycho991.kombu.shoppingcatalog

/**
 * The starter catalog of one [language] (design D1–D3 of shopping-suggestions): the groups' names in that language,
 * the [items], and finding the group of a name.
 */
public class ShoppingCatalog internal constructor(
    /** The language of this catalog. */
    public val language: CatalogLanguage,
    private val groupNames: Map<CatalogGroup, String>,
    /** The items in the order of the catalog file. */
    public val items: List<CatalogItem>,
) {
    private val bySpelling: Map<String, CatalogItem> =
        items.flatMap { item -> item.spellings.map { key(it) to item } }.toMap()

    /** The spellings a German compound word may end with, the longest first (design D3, step 3). */
    private val endings: List<Pair<String, CatalogItem>> =
        if (language == CatalogLanguage.GERMAN) {
            bySpelling.entries
                .filter { (spelling, _) -> ' ' !in spelling && spelling.length >= MIN_ENDING_LENGTH }
                .map { it.key to it.value }
                .sortedByDescending { it.first.length }
        } else {
            emptyList()
        }

    /** The name of [group] in this catalog's language, as the shopping list shows and stores it. */
    public fun groupName(group: CatalogGroup): String = groupNames.getValue(group)

    /** The group of [name], or `null` when it matches no item (spec "Finding an item's group"). */
    public fun groupOf(name: String): CatalogGroup? = itemOf(name)?.group

    /**
     * The item [name] stands for, or `null`; see [groupOf] for the rules (design D3): the whole name, then its ends
     * from the longest to the last word (`organic peanut butter` → `peanut butter`), then its other words from the
     * last to the first, and for German a word that ends with a spelling.
     */
    public fun itemOf(name: String): CatalogItem? {
        val words = words(name)
        val ends = (1 until words.size).map { words.drop(it).joinToString(" ") }
        val earlier = words.dropLast(1).asReversed()
        return bySpelling[words.joinToString(" ")]
            ?: ends.firstNotNullOfOrNull(bySpelling::get)
            ?: earlier.firstNotNullOfOrNull(bySpelling::get)
            ?: words.asReversed().firstNotNullOfOrNull(::compound)
    }

    /**
     * The mark of the item [name] stands for in recipes, or `null` (spec shopping-catalog, "Pantry staples and items
     * left out of recipes", design D2 of recipe-shopping): only the whole name and then its ends, the longest first,
     * count, and the first item found decides, marked or not. Earlier words and compounds do not count, so that
     * `Zuckerschoten` is not sugar and `Mineralwasser` is not water.
     */
    public fun markOf(name: String): ItemMark? {
        val words = words(name)
        return words.indices.firstNotNullOfOrNull { bySpelling[words.drop(it).joinToString(" ")] }?.mark
    }

    /** The item a German compound [word] ends with, the longest spelling first (design D3, step 3). */
    private fun compound(word: String): CatalogItem? = endings.firstOrNull { word.endsWith(it.first) }?.second

    /** Loading a catalog. */
    public companion object {
        private const val MIN_ENDING_LENGTH = 4

        /** Loads the catalog of [language] from the module's resources. */
        public fun load(language: CatalogLanguage): ShoppingCatalog {
            val stream = checkNotNull(ShoppingCatalog::class.java.getResourceAsStream(language.fileName)) {
                "Missing catalog file ${language.fileName}"
            }
            return parse(language, stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }

        /** Reads a catalog file (design D2); throws [IllegalArgumentException] naming the line of the first error. */
        internal fun parse(language: CatalogLanguage, text: String): ShoppingCatalog =
            CatalogFile(language).apply { text.lines().forEachIndexed(::read) }.finish()
    }
}

/** The state while reading a catalog file line by line. */
private class CatalogFile(private val language: CatalogLanguage) {
    private val groupNames = linkedMapOf<CatalogGroup, String>()
    private val items = mutableListOf<CatalogItem>()
    private val spellings = mutableSetOf<String>()
    private var group: CatalogGroup? = null

    fun read(index: Int, raw: String) {
        val line = raw.trim()
        val number = index + 1
        when {
            line.isEmpty() || line.startsWith("#") -> Unit
            line.startsWith("[") -> header(number, line)
            else -> item(number, line)
        }
    }

    private fun header(number: Int, line: String) {
        val match = requireNotNull(HEADER.matchEntire(line)) { "Line $number: malformed group header" }
        val (key, name) = match.destructured
        val found = requireNotNull(CatalogGroup.entries.firstOrNull { it.name == key }) {
            "Line $number: unknown group $key"
        }
        require(found !in groupNames) { "Line $number: group $key twice" }
        groupNames[found] = name.trim()
        group = found
    }

    private fun item(number: Int, line: String) {
        val current = requireNotNull(group) { "Line $number: item before the first group" }
        val mark = MARKS[line.first()]?.takeIf { line.length == 1 || line[1].isWhitespace() }
        val spelled = if (mark == null) line else line.drop(1).trim()
        require(spelled.isNotEmpty()) { "Line $number: marker without spellings" }
        val names = spelled.split('|').map { it.trim() }
        require(names.none { key(it).isEmpty() }) { "Line $number: empty spelling" }
        names.forEach { require(spellings.add(key(it))) { "Line $number: spelling $it twice" } }
        items += CatalogItem(names, current, mark)
    }

    fun finish(): ShoppingCatalog {
        val missing = CatalogGroup.entries - groupNames.keys
        require(missing.isEmpty()) { "Missing groups: ${missing.joinToString()}" }
        val empty = CatalogGroup.entries.filter { group -> items.none { it.group == group } }
        require(empty.isEmpty()) { "Groups without items: ${empty.joinToString()}" }
        return ShoppingCatalog(language, groupNames, items)
    }

    private companion object {
        val HEADER = Regex("""\[([A-Z_]+)]\s*(\S.*)""")
        val MARKS = mapOf('*' to ItemMark.PANTRY, '-' to ItemMark.LEFT_OUT)
    }
}
