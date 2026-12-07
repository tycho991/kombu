package io.github.tycho991.kombu.report

/**
 * The parts of the bug reporter (spec bug-reporting), present only in builds with a report repository and a client
 * ID of the GitHub App (design D11 of in-app-bug-reporter).
 *
 * @property preferences the switch and the prompted crash.
 * @property account the GitHub sign-in.
 * @property clock the time in epoch milliseconds.
 */
class Reporting(
    val preferences: ReportPreferences,
    val account: GitHubAccountStore,
    val clock: () -> Long = System::currentTimeMillis,
) {
    /** Where on GitHub the user revokes Kombu's access, which signing out cannot do (design D3). */
    companion object {
        /** The page of authorized GitHub Apps. */
        const val REVOKE_ADDRESS: String = "https://github.com/settings/apps/authorizations"
    }
}
