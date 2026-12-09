package io.github.tycho991.kombu.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import io.github.tycho991.kombu.KombuApplication
import io.github.tycho991.kombu.recordUpdateError
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Receives the package installer's result for an update and hands it to [InstallResults] (design D5). */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // A process this broadcast started is not started to show an activity; mark it before anything else runs
        // (design D8 of app-icon).
        (context.applicationContext as? KombuApplication)?.starts?.ranInBackground()
        val provider = context.applicationContext as? UpdateComponentsProvider ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        val version = intent.getStringExtra(EXTRA_VERSION)?.let(ReleaseVersion::parse)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1).takeIf { it >= 0 }
        val byUser = intent.getBooleanExtra(EXTRA_BY_USER, false)
        val pending = goAsync()
        scope.launch {
            try {
                provider.updateComponents.results.handle(status, confirmation, version, session, byUser)
            } catch (failure: IOException) {
                // The update's state could not be stored; the next attempt offers the update again.
                recordUpdateError(context, failure)
            } finally {
                pending.finish()
            }
        }
    }

    /** The extra with the version a result belongs to. */
    companion object {
        /** The version of the session whose result this is. */
        const val EXTRA_VERSION = "io.github.tycho991.kombu.update.VERSION"

        /** Whether the user started the install with "Install now". */
        const val EXTRA_BY_USER = "io.github.tycho991.kombu.update.BY_USER"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

/**
 * What the installer's result means for the ready update (design D5): a confirmation is kept for its session and
 * offered through a notification, and for "Install now" also handed to [openNow], which opens it at once while Kombu
 * is on screen; a success clears the update, a refusal rejects its version, and anything else keeps it for the next
 * attempt. A result of another version than the ready one, or of another session than the latest, is ignored.
 */
class InstallResults(
    private val preferences: UpdatePreferences,
    private val notifications: UpdateNotifications,
    /** The lock of the ready update, shared with [UpdateCheck]. */
    private val lock: Mutex,
    /** Whether an install session still exists; a "needs confirmation" of an ended one is ignored. */
    private val sessionExists: (Int) -> Boolean = { true },
    /** Abandons an install session whose confirmation could not be kept, so that the next attempt starts over. */
    private val abandonSession: (Int) -> Unit = {},
    private val openNow: (Intent) -> Unit = {},
    /** Records an error where the update gives up in the error log (spec error-log). */
    private val recordError: (Throwable) -> Unit = {},
) {
    /** Handles [status] of [session] for [version], with Android's [confirmation] when it needs one. */
    suspend fun handle(
        status: Int,
        confirmation: Intent?,
        version: ReleaseVersion?,
        session: Int? = null,
        byUser: Boolean = false,
    ): Unit = lock.withLock {
        try {
            apply(status, confirmation, version, session, byUser)
        } catch (failure: IOException) {
            // A confirmation that could be neither kept nor shown must not leave its session counting as installing.
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && session != null) abandonSession(session)
            throw failure
        }
    }

    private suspend fun apply(
        status: Int,
        confirmation: Intent?,
        version: ReleaseVersion?,
        session: Int?,
        byUser: Boolean,
    ) {
        val ready = preferences.ready.first()
        if (older(ready, version, session)) return
        // Any other result ends the wait for the confirmation of this session.
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION && session != null) {
            preferences.clearConfirmation(session)
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                // Results arrive in any order: after the session ended, its confirmation is no longer wanted.
                if (ready != null && confirmation != null && session?.let(sessionExists) != false) {
                    confirm(ready.version, confirmation, session, byUser)
                }

            PackageInstaller.STATUS_SUCCESS -> {
                notifications.cancel()
                preferences.clearReady()
                ready?.file?.delete()
            }

            in REFUSED -> {
                notifications.cancel()
                ready?.let {
                    preferences.reject(it.version)
                    it.file.delete()
                }
            }

            // Aborted (also a dismissed confirmation), blocked or out of storage: offered again at the next
            // check. The confirmation's notification would only open the ended session.
            else -> notifications.cancel()
        }
    }

    /**
     * Offers Android's [confirmation] of [version]. It is kept for [session] first: "Install now" opens it again and a
     * check brings the notification back. If it cannot be kept, its session is abandoned and nothing dead is shown. It
     * opens at once only when the user asked; the notification is posted all the same, because Android may drop that
     * start without a sign.
     */
    private suspend fun confirm(version: ReleaseVersion, confirmation: Intent, session: Int?, byUser: Boolean) {
        val kept = session?.let { keep(KeptConfirmation(it, version, confirmation.toUri(Intent.URI_INTENT_SCHEME))) }
        if (kept != false) {
            if (byUser) openNow(confirmation)
            notifications.confirm(version, confirmation)
        }
    }

    /**
     * Keeps [confirmation] for "Install now" and the checks, and returns whether it could. If it cannot be stored, its
     * session is abandoned, so that it does not count as installing and the next attempt starts over.
     */
    private suspend fun keep(confirmation: KeptConfirmation): Boolean = try {
        preferences.setConfirmation(confirmation)
        true
    } catch (failure: IOException) {
        recordError(failure)
        abandonSession(confirmation.session)
        false
    }

    /**
     * Kombu was replaced and now runs [installedCode]: the update notification goes, unless the ready update is still
     * newer, for example after an older version was installed by hand.
     */
    suspend fun replaced(installedCode: Long): Unit = lock.withLock {
        val ready = preferences.ready.first()
        if (ready == null || ready.version.code <= installedCode) notifications.cancel()
    }

    /** Whether a result is late, of an older session: it must not touch a newer ready update. */
    private suspend fun older(ready: ReadyUpdate?, version: ReleaseVersion?, session: Int?): Boolean =
        (version != null && ready?.version != version) || (session != null && session != preferences.session.first())

    private companion object {
        /** Results that will not change by trying again with the same APK, such as another signing key. */
        val REFUSED = setOf(
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INVALID,
        )
    }
}
