package io.github.tycho991.kombu.bugreport

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The error log (spec error-log, "Size of the log", design D7).
 *
 * @property entries the most recent entries, oldest first, at most [MAX_ENTRIES].
 */
@Serializable
public data class ErrorLog(public val entries: List<ErrorEntry> = emptyList()) {
    /** This log with [entry] added as the newest; the oldest entries beyond [MAX_ENTRIES] are dropped. */
    public operator fun plus(entry: ErrorEntry): ErrorLog = ErrorLog((entries + entry).takeLast(MAX_ENTRIES))

    /** The newest crash in the log, or `null`. */
    public val newestCrash: ErrorEntry? get() = entries.lastOrNull { it.crash }

    /** The log in its stored JSON form. */
    public fun encode(): String = json.encodeToString(serializer(), this)

    /** The size of the log and its stored form. */
    public companion object {
        /** The most entries the log keeps. */
        public const val MAX_ENTRIES: Int = 50

        private val json = Json { ignoreUnknownKeys = true }

        /** The log stored as [text]; anything unreadable, empty or foreign gives an empty log. */
        public fun decode(text: String): ErrorLog = try {
            json.decodeFromString(serializer(), text).let { ErrorLog(it.entries.takeLast(MAX_ENTRIES)) }
        } catch (
            // Swallowed on purpose: broken, foreign or empty text (SerializationException is an
            // IllegalArgumentException too) holds nothing readable, so an empty log loses nothing.
            @Suppress("SwallowedException") unreadable: IllegalArgumentException,
        ) {
            ErrorLog()
        }
    }
}
