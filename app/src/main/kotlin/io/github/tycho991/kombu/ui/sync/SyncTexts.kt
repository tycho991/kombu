package io.github.tycho991.kombu.ui.sync

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.cookbookclient.CookbookVersion
import io.github.tycho991.kombu.data.recipes.SyncProblem
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** [epochMillis] as date and time in the format of [locale]. */
fun formatTime(epochMillis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(epochMillis))

/** The user-facing explanation of a sync problem (design D12 of recipe-sync), from the string resources. */
@Composable
fun SyncProblem.message(): String = when (this) {
    SyncProblem.Offline -> stringResource(R.string.sync_problem_offline)

    is SyncProblem.ServerError -> stringResource(R.string.sync_problem_server, statusCode)

    SyncProblem.CredentialsRejected -> stringResource(R.string.sync_problem_credentials)

    SyncProblem.CookbookMissing -> stringResource(R.string.sync_problem_cookbook_missing)

    is SyncProblem.CookbookTooOld ->
        stringResource(R.string.sync_problem_cookbook_too_old, version, CookbookVersion.MINIMUM.toString())
}

/**
 * The state of the light in a few words (design D7 of shopping-list-layout), for screen readers and as the heading
 * of the status sheet: what runs, what needs the user, or what waits.
 */
@Composable
internal fun SyncLight.summary(): String {
    val waiting = pluralStringResource(R.plurals.bar_pending, pending, pending)
    return when {
        running -> stringResource(R.string.sync_running)
        problem == SyncProblem.CredentialsRejected -> stringResource(R.string.bar_sign_in)
        attention > 0 -> pluralStringResource(R.plurals.bar_attention, attention, attention)
        problem is SyncProblem.ServerError -> stringResource(R.string.bar_failed)
        problem != null && problem != SyncProblem.Offline -> stringResource(R.string.bar_not_possible)
        problem == SyncProblem.Offline && pending > 0 -> "${stringResource(R.string.bar_offline)} · $waiting"
        problem == SyncProblem.Offline -> stringResource(R.string.bar_offline)
        pending > 0 -> waiting
        else -> stringResource(R.string.sync_light_synced)
    }
}
