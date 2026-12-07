package io.github.tycho991.kombu.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tycho991.kombu.bugreport.ReportKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Name of the DataStore file with the unsent report; it holds the user's text and is excluded from backups. */
const val REPORT_DRAFT_DATASTORE_NAME = "report_draft"

/**
 * A report as the user writes it (spec bug-reporting, "The report sheet" and "App state and error log are optional").
 *
 * @property kind bug or wish.
 * @property title the issue title.
 * @property description the description, at most [MAX_DESCRIPTION] characters.
 * @property includeState whether the app state goes with the report.
 * @property includeLog whether the error log goes with the report.
 */
data class ReportDraft(
    val kind: ReportKind = ReportKind.BUG,
    val title: String = "",
    val description: String = "",
    val includeState: Boolean = true,
    val includeLog: Boolean = true,
) {
    /** Whether the draft may be sent: the title is not blank. */
    val sendable: Boolean get() = title.isNotBlank()

    /** Whether there is nothing to keep. */
    val empty: Boolean get() = title.isBlank() && description.isBlank()

    /** This draft as [kind], with the state and the log on for a bug and off for a wish. */
    fun withKind(kind: ReportKind): ReportDraft =
        if (kind == this.kind) this else copy(kind = kind, includeState = kind.bug, includeLog = kind.bug)

    /** The limits of a draft. */
    companion object {
        /** The most characters of a description (design D4: the issue text stays below GitHub's cap). */
        const val MAX_DESCRIPTION: Int = 10_000
    }
}

private val ReportKind.bug: Boolean get() = this == ReportKind.BUG

/**
 * The unsent report (design D9 of in-app-bug-reporter): saved on every change, so that closing the sheet, ending Kombu
 * or a crash keeps it, and removed after a successful send or when the user discards it.
 */
class ReportDraftStore(private val dataStore: DataStore<Preferences>) {
    /** The stored draft, or `null` when there is none. */
    val draft: Flow<ReportDraft?> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { preferences ->
                if (preferences.asMap().isEmpty()) {
                    null
                } else {
                    ReportDraft(
                        kind = ReportKind.entries.firstOrNull { it.key == preferences[KIND] } ?: ReportKind.BUG,
                        title = preferences[TITLE].orEmpty(),
                        description = preferences[DESCRIPTION].orEmpty(),
                        includeState = preferences[INCLUDE_STATE] ?: true,
                        includeLog = preferences[INCLUDE_LOG] ?: true,
                    )
                }
            }

    /** The stored draft now, or `null`. */
    suspend fun current(): ReportDraft? = draft.first()

    /** Stores [draft]. */
    suspend fun save(draft: ReportDraft) {
        dataStore.edit { preferences ->
            preferences[KIND] = draft.kind.key
            preferences[TITLE] = draft.title
            preferences[DESCRIPTION] = draft.description.take(ReportDraft.MAX_DESCRIPTION)
            preferences[INCLUDE_STATE] = draft.includeState
            preferences[INCLUDE_LOG] = draft.includeLog
        }
    }

    /** Removes the draft. */
    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val KIND = stringPreferencesKey("kind")
        val TITLE = stringPreferencesKey("title")
        val DESCRIPTION = stringPreferencesKey("description")
        val INCLUDE_STATE = booleanPreferencesKey("include_state")
        val INCLUDE_LOG = booleanPreferencesKey("include_log")
    }
}
