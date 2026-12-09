package io.github.tycho991.kombu.bugreport

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * The kind of a report.
 *
 * @property key the English name its marker names.
 */
public enum class ReportKind(public val key: String) {
    /** A bug. */
    BUG("bug"),

    /** A wish. */
    WISH("wish"),
}

/**
 * A report as the user confirms it (spec bug-reporting, "The report sheet"): its [kind], [title] and [description] as
 * written, the [appVersion] for the marker, and the app [state] and error [log] when the user includes them.
 */
public data class Report(
    val kind: ReportKind,
    val title: String,
    val description: String,
    val appVersion: String,
    val state: AppState? = null,
    val log: ErrorLog? = null,
)

/**
 * The [title] and Markdown [body] of the GitHub issue for a report (spec bug-reporting, "The issue text", design D5):
 * the description as written, then the app state and the error log, each folded, and on the last line a hidden marker
 * naming the kind. Apart from what the user wrote, the text is English, whatever the app language. The body never
 * exceeds [MAX_BODY]: the oldest log entries are left out until it fits.
 */
public data class IssueText(public val title: String, public val body: String) {
    /** Rendering reports. */
    public companion object {
        /** The most characters GitHub takes for the body of an issue. */
        public const val MAX_BODY: Int = 65_536

        /** The issue text of [report]; see [MAX_BODY]. */
        public fun of(report: Report): IssueText {
            var kept = report.log?.entries?.size ?: 0
            var body = body(report, kept)
            while (body.length > MAX_BODY && kept > 0) {
                kept--
                body = body(report, kept)
            }
            return IssueText(report.title.trim(), body)
        }

        /** The hidden last line that the repository's workflow reads to label the issue (design D10). */
        public fun marker(report: Report): String =
            "<!-- kombu-report: ${report.kind.key}; app ${inline(report.appVersion)} -->"

        /** The body of [report] with the newest [kept] entries of its log. */
        private fun body(report: Report, kept: Int): String {
            val parts = buildList {
                add(report.description.trim())
                report.state?.let { add(stateSection(it)) }
                report.log?.let { add(logSection(it, kept)) }
                add(marker(report))
            }
            return parts.filter { it.isNotEmpty() }.joinToString("\n\n") + "\n"
        }

        private fun stateSection(state: AppState): String {
            val rows = listOf(
                "App" to "${state.version} (${state.channel.key} channel, ${state.buildType.key} build)",
                "Android" to "${state.androidRelease} (API ${state.apiLevel})",
                "Device" to "${state.manufacturer} ${state.model}",
                "Language" to state.language,
                "Screen" to "${state.screen.area.key} / ${state.screen.key}",
                "Account" to if (state.signedIn) "signed in" else "not signed in",
                "Sync" to state.syncs.joinToString("; ") { sync(it) },
                "Pending" to state.syncs.joinToString(", ") { "${it.area.key} ${it.pending}" },
                "Conflicts" to state.syncs.filter { it.conflicts > 0 }
                    .joinToString(", ") { "${it.area.key} ${it.conflicts}" }
                    .ifEmpty { "none" },
            )
            val table = rows.joinToString("\n") { (field, value) -> "| $field | ${cell(value)} |" }
            return "<details><summary>App state</summary>\n\n| Field | Value |\n|---|---|\n$table\n\n</details>"
        }

        private fun sync(sync: AreaSync): String = buildString {
            append(sync.area.key).append(' ').append(sync.outcome.key)
            sync.status?.let { append(' ').append(it) }
            sync.at?.let { append(' ').append(MINUTES.format(Instant.ofEpochMilli(it))) }
        }

        private fun logSection(log: ErrorLog, kept: Int): String {
            val entries = log.entries.takeLast(kept)
            val lines = entries.flatMap(::entryLines).ifEmpty { listOf("(empty)") }
            val block = lines.joinToString("\n") { "    $it" }
            val count = when {
                kept == log.entries.size -> "${log.entries.size}"
                kept == 0 -> "left out: too long"
                else -> "newest $kept of ${log.entries.size}"
            }
            return "<details><summary>Error log ($count)</summary>\n\n$block\n\n</details>"
        }

        private fun entryLines(entry: ErrorEntry): List<String> {
            val time = Instant.ofEpochMilli(entry.time).truncatedTo(ChronoUnit.SECONDS)
            val what = when (val kind = entry.kind) {
                is ErrorKind.Problem -> kind.problem.key + (kind.status?.let { " $it" } ?: "")
                is ErrorKind.Caught -> kind.classes.joinToString(" < ")
                is ErrorKind.Crash -> "crash " + kind.classes.joinToString(" < ")
            }
            return listOf("$time ${entry.area.key} $what") + entry.frames.map { "    at $it" }
        }

        /** [value] fit for a table cell: on one line, with no pipe that would split the cell. */
        private fun cell(value: String): String = inline(value).replace("|", "\\|")

        /** [value] on one line, without anything that could end the marker comment: no two hyphens in a row. */
        private fun inline(value: String): String = value.replace(Regex("\\s+"), " ").replace(Regex("-(?=-)"), "- ")

        private val MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm'Z'").withZone(ZoneOffset.UTC)
    }
}
