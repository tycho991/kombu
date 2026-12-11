package io.github.tycho991.kombu.chores

import java.io.ByteArrayOutputStream

/**
 * The Kombu link an NFC tag or a QR code carries for a chore or a room (spec chore-tags, design D1 of chores-by-tag):
 * `kombu://chore/<UID>` or `kombu://room/<name>`, the part after the kind percent-encoded as UTF-8. A link holds
 * nothing else, no server, account or list, so that one tag serves every member of the household.
 */
public sealed interface ChoreTagLink {
    /** The link as text, as written to a tag or drawn as a QR code. */
    public val text: String

    /** The chore whose task has the iCalendar [uid]; the UID is the same for every member and survives renaming. */
    public data class Chore(val uid: String) : ChoreTagLink {
        override val text: String get() = "$PREFIX$CHORE/${encode(uid)}"
    }

    /** The room [name], the first category of its chores. */
    public data class Room(val name: String) : ChoreTagLink {
        override val text: String get() = "$PREFIX$ROOM/${encode(name)}"
    }

    /** Reads links. */
    public companion object {
        /** The link scheme, also used in the app's intent filters. */
        public const val SCHEME: String = "kombu"

        private const val PREFIX = "$SCHEME://"
        private const val CHORE = "chore"
        private const val ROOM = "room"

        /** Whether [link] uses the Kombu scheme, readable or not. */
        public fun isKombu(link: String): Boolean = link.startsWith("$SCHEME:", ignoreCase = true)

        /**
         * The chore or room [link] names, or `null` when it is not a readable Kombu link: another scheme, an unknown
         * kind, an empty or badly encoded part, or more than one path segment.
         */
        public fun parse(link: String): ChoreTagLink? {
            if (!link.startsWith(PREFIX, ignoreCase = true)) return null
            val kind = link.substring(PREFIX.length).substringBefore('/', missingDelimiterValue = "")
            val value = link.substring(PREFIX.length + kind.length).removePrefix("/")
            val decoded = value.takeIf { it.isNotEmpty() && it.none(::isReserved) }?.let(::decode)
            return when {
                decoded.isNullOrBlank() -> null
                kind.equals(CHORE, ignoreCase = true) -> Chore(decoded)
                kind.equals(ROOM, ignoreCase = true) -> Room(decoded)
                else -> null
            }
        }

        private fun isHexDigit(char: Char): Boolean = char in '0'..'9' || char.uppercaseChar() in 'A'..'F'

        /** Characters that may not appear unencoded in the part after the kind. */
        private fun isReserved(char: Char): Boolean = char in "/?#" || char.isWhitespace()

        /** Percent-encodes everything but the unreserved characters of RFC 3986, as UTF-8. */
        private fun encode(value: String): String = buildString {
            value.toByteArray(Charsets.UTF_8).forEach { byte ->
                val char = (byte.toInt() and BYTE).toChar()
                if ((char.isLetterOrDigit() && char.code < ASCII_END) || char in "-._~") {
                    append(char)
                } else {
                    append('%').append(HEX[char.code shr NIBBLE]).append(HEX[char.code and LOW])
                }
            }
        }

        /** Decodes percent-escapes as UTF-8; a `+` stays a plus. `null` for a broken escape or invalid UTF-8. */
        private fun decode(value: String): String? {
            val bytes = ByteArrayOutputStream()
            var index = 0
            while (index < value.length) {
                val char = value[index]
                if (char == '%') {
                    val hex = value.substring(index + 1, minOf(index + ESCAPE, value.length))
                    // Two hex digits exactly: toIntOrNull alone would take a sign such as in `%+4`.
                    if (hex.length != ESCAPE - 1 || !hex.all(::isHexDigit)) return null
                    bytes.write(hex.toInt(RADIX))
                    index += ESCAPE
                } else {
                    bytes.write(char.toString().toByteArray(Charsets.UTF_8))
                    index++
                }
            }
            val raw = bytes.toByteArray()
            val text = String(raw, Charsets.UTF_8)
            return text.takeIf { it.toByteArray(Charsets.UTF_8).contentEquals(raw) }
        }

        private const val HEX = "0123456789ABCDEF"
        private const val BYTE = 0xFF
        private const val LOW = 0x0F
        private const val NIBBLE = 4
        private const val ASCII_END = 0x80
        private const val ESCAPE = 3
        private const val RADIX = 16
    }
}
