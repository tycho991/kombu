package io.github.tycho991.kombu.osmclient

/**
 * The identity of a store: its OpenStreetMap element (design D1 of store-detection), written as `node/123`,
 * `way/456` or `relation/789` in `X-KOMBU-STORE`.
 *
 * @property type the kind of element.
 * @property number the element's number within its kind.
 */
public data class StoreId(val type: ElementType, val number: Long) {
    override fun toString(): String = "${type.text}/$number"

    /** Reads identities. */
    public companion object {
        /** The identity [text] names, or `null` when it is no `<type>/<positive number>`. */
        public fun parse(text: String): StoreId? {
            val match = PATTERN.matchEntire(text.trim()) ?: return null
            val type = ElementType.entries.first { it.text == match.groupValues[1] }
            return match.groupValues[2].toLongOrNull()?.takeIf { it > 0 }?.let { StoreId(type, it) }
        }

        private val PATTERN = Regex("(node|way|relation)/([0-9]+)")
    }
}

/** The kind of an OpenStreetMap element. */
public enum class ElementType(internal val text: String) {
    /** A single point. */
    NODE("node"),

    /** A line or area, such as a building's outline. */
    WAY("way"),

    /** A group of elements, such as a building with holes. */
    RELATION("relation"),
}
