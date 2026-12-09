package io.github.tycho991.kombu.bugreport

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Kombu's own kind of a problem that ended a sync run.
 *
 * @property key the English name a report shows.
 */
public enum class ProblemKind(public val key: String) {
    /** The server could not be reached. */
    OFFLINE("offline"),

    /** The server answered with an error. */
    SERVER_ERROR("server error"),

    /** The server rejected the stored credentials. */
    CREDENTIALS_REJECTED("credentials rejected"),

    /** The Cookbook app is missing on the server. */
    COOKBOOK_MISSING("cookbook missing"),

    /** The Cookbook app on the server is too old. */
    COOKBOOK_TOO_OLD("cookbook too old"),
}

/** What went wrong in an [ErrorEntry] (design D7 of in-app-bug-reporter). */
@Serializable
public sealed interface ErrorKind {
    /**
     * A problem that ended a sync run.
     *
     * @property problem its kind.
     * @property status the HTTP status, when there is one.
     */
    @Serializable
    @SerialName("problem")
    public data class Problem(public val problem: ProblemKind, public val status: Int? = null) : ErrorKind

    /**
     * A caught exception.
     *
     * @property classes the class names of the exception and then of its causes, at most [MAX_CAUSES] causes.
     */
    @Serializable
    @SerialName("exception")
    public data class Caught(public val classes: List<String>) : ErrorKind

    /**
     * A crash.
     *
     * @property classes the class names of the exception that ended Kombu and then of its causes.
     */
    @Serializable
    @SerialName("crash")
    public data class Crash(public val classes: List<String>) : ErrorKind
}

/**
 * One entry of the error log (spec error-log, "Contents of an entry", design D7): when, in which [area] and what went
 * wrong, and for an exception the [frames] in Kombu's own code it passed through, as `class.method(File.kt:line)`.
 * It holds no message, URL or text from a server, and so no personal data (spec error-log, "No personal data in the
 * log").
 *
 * @property time when the error happened, in epoch milliseconds (UTC).
 * @property area where it happened.
 * @property kind what went wrong.
 * @property frames the places in Kombu's own code, at most [MAX_FRAMES].
 */
@Serializable
public data class ErrorEntry(
    val time: Long,
    val area: Area,
    val kind: ErrorKind,
    val frames: List<String> = emptyList(),
) {
    /** Whether this entry is a crash. */
    public val crash: Boolean get() = kind is ErrorKind.Crash

    /** Making entries. */
    public companion object {
        /** The package of Kombu's own code; only frames in it are kept. */
        public const val OWN_PACKAGE: String = "io.github.tycho991.kombu."

        /** The most frames an entry keeps. */
        public const val MAX_FRAMES: Int = 8

        /**
         * The entry for [throwable] in [area] at [time]: its class and those of its causes, and the frames of all
         * of them in Kombu's own code, at most [MAX_FRAMES]; a [crash] when it ended Kombu. It never reads the
         * message, the localized message or the text of [throwable] or its causes.
         */
        public fun of(throwable: Throwable, area: Area, time: Long, crash: Boolean = false): ErrorEntry {
            val chain = causes(throwable)
            val classes = chain.take(MAX_CAUSES + 1).map { it.javaClass.name }
            val frames = chain.asSequence()
                .flatMap { it.stackTrace.asSequence() }
                .filter { it.className.startsWith(OWN_PACKAGE) }
                .map { "${it.className}.${it.methodName}(${it.fileName ?: "Unknown Source"}:${it.lineNumber})" }
                .take(MAX_FRAMES)
                .toList()
            val kind = if (crash) ErrorKind.Crash(classes) else ErrorKind.Caught(classes)
            return ErrorEntry(time, area, kind, frames)
        }

        /** The entry for a sync [problem] in [area] at [time], with the HTTP [status] when there is one. */
        public fun problem(problem: ProblemKind, area: Area, time: Long, status: Int? = null): ErrorEntry =
            ErrorEntry(time, area, ErrorKind.Problem(problem, status))

        /** [throwable] and its causes, each once, also when the causes form a loop. */
        private fun causes(throwable: Throwable): List<Throwable> {
            val chain = mutableListOf<Throwable>()
            var current: Throwable? = throwable
            while (current != null && chain.none { it === current }) {
                chain += current
                current = current.cause
            }
            return chain
        }
    }
}

/** The most causes an entry names after the exception itself. */
public const val MAX_CAUSES: Int = 5
