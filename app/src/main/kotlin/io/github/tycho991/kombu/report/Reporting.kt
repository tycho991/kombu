package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.data.errors.ErrorLogStore

/**
 * The parts of the bug reporter (spec bug-reporting), present only in builds with a report repository and a client
 * ID of the GitHub App (design D11 of in-app-bug-reporter).
 *
 * @property preferences the switch and the prompted crash.
 * @property account the GitHub sign-in.
 * @property drafts the unsent report.
 * @property github GitHub, for the configured app and repository.
 * @property errorLog the error log on the device.
 * @property state the source of the app state.
 * @property clock the time in epoch milliseconds.
 */
class Reporting(
    val preferences: ReportPreferences,
    val account: GitHubAccountStore,
    val drafts: ReportDraftStore,
    val github: ReportGitHub,
    val errorLog: ErrorLogStore,
    val state: AppStateSource,
    val clock: () -> Long = System::currentTimeMillis,
) {
    /** Where on GitHub the user revokes Kombu's access, which signing out cannot do (design D3). */
    companion object {
        /** The page of authorized GitHub Apps. */
        const val REVOKE_ADDRESS: String = "https://github.com/settings/apps/authorizations"
    }
}
