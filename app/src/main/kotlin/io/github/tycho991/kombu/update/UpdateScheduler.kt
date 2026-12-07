package io.github.tycho991.kombu.update

import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.tycho991.kombu.recordUpdateError
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.transformLatest
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** The state of the user's "Check for updates" (spec "Version and update controls"). */
sealed interface ManualCheck {
    /** No manual check since the app started, or its result is gone. */
    data object Idle : ManualCheck

    /** The check runs or waits for a network. */
    data object Running : ManualCheck

    /** The check ended with [outcome]. */
    data class Done(val outcome: CheckOutcome) : ManualCheck
}

/** Scheduling of update checks and installs, as the app uses it; [UpdateScheduler] implements it. */
interface UpdateControl {
    /** Looks now and about every 12 hours, over an unmetered network (spec "Looking for updates"). */
    fun startAutomatic()

    /** Stops looking and installing by itself; a manual check and "Install now" still work. */
    fun stopAutomatic()

    /** Looks now, over any network, for the user. */
    fun checkNow()

    /** The state of the last manual check. */
    val manual: Flow<ManualCheck>

    /** Tries to install the ready update after [minutes], replacing an earlier attempt (design D5). */
    fun installLater(minutes: Long)

    /** Drops a pending install attempt after leaving, because the app is in use again. */
    fun cancelPendingInstall()

    /** Tries to install the ready update again after [minutes], because the app was in use; returning keeps it. */
    fun retryInstall(minutes: Long)
}

/** The parts the update workers need; the application provides them. */
interface UpdateComponents {
    /** One look for an update. */
    val check: UpdateCheck

    /** Installing once nobody uses the app. */
    val installer: IdleInstaller

    /** What the installer's results mean for the ready update. */
    val results: InstallResults
}

/** Gives the update workers their [UpdateComponents]; implemented by the application. */
interface UpdateComponentsProvider {
    /** The parts of the updater. */
    val updateComponents: UpdateComponents
}

/** Starts an install of the ready update when the app is not in use, or later (design D5). */
fun interface IdleInstaller {
    /** Installs the ready update now if nobody uses the app, or tries again later. */
    suspend fun installWhenIdle()
}

/** [UpdateControl] on WorkManager (design D4 of app-updates). */
class UpdateScheduler(private val workManager: WorkManager) : UpdateControl {
    /** The manual check requested since the app started; WorkManager also keeps older results for a while. */
    private val requested = MutableStateFlow<UUID?>(null)

    /** The latest request WorkManager has listed at least once. */
    @Volatile
    private var listed: UUID? = null

    /** Emits again once a new request is no longer "just requested", so that its state is read again then. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val timeout: Flow<Unit> = requested.transformLatest {
        emit(Unit)
        if (it != null) {
            delay(JUST_REQUESTED_MILLIS)
            emit(Unit)
        }
    }

    /** When the latest manual check was requested, in time since boot. */
    @Volatile
    private var requestedAt = 0L

    private fun justRequested() = SystemClock.elapsedRealtime() - requestedAt < JUST_REQUESTED_MILLIS

    override val manual: Flow<ManualCheck> =
        combine(workManager.getWorkInfosForUniqueWorkFlow(MANUAL), requested, timeout) { infos, id, _ ->
            when (id) {
                // A check from an earlier run counts only while it still runs, so that a tap does not replace it.
                null -> if (infos.any { !it.state.isFinished }) ManualCheck.Running else ManualCheck.Idle

                // Just requested and not listed yet: running, for a few seconds. Listed once and gone, or never
                // listed: idle, so the button never sticks.
                else -> infos.firstOrNull { it.id == id }
                    ?.also { listed = id }
                    ?.toManualCheck()
                    ?: if (id != listed && justRequested()) ManualCheck.Running else ManualCheck.Idle
            }
        }

    private fun WorkInfo.toManualCheck(): ManualCheck = when (state) {
        WorkInfo.State.SUCCEEDED -> ManualCheck.Done(outputData.toOutcome())
        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED -> ManualCheck.Running
        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> ManualCheck.Idle
    }

    override fun startAutomatic() {
        val periodic = PeriodicWorkRequestBuilder<UpdateCheckWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(AUTOMATIC_CONSTRAINTS)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
        val atStart = OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(AUTOMATIC_CONSTRAINTS).build()
        workManager.enqueueUniqueWork(AT_START, ExistingWorkPolicy.KEEP, atStart)
    }

    override fun stopAutomatic() {
        listOf(PERIODIC, AT_START, INSTALL, RETRY).forEach(workManager::cancelUniqueWork)
    }

    override fun checkNow() {
        // No network constraint: without a network the check fails at once and says so (spec "Manual check without
        // network"), instead of waiting with the button disabled.
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(workDataOf(KEY_MANUAL to true))
            .build()
        // First, so that the new request shows as running until WorkManager lists it.
        requestedAt = SystemClock.elapsedRealtime()
        requested.value = request.id
        workManager.enqueueUniqueWork(MANUAL, ExistingWorkPolicy.REPLACE, request)
    }

    override fun installLater(minutes: Long) {
        val request = OneTimeWorkRequestBuilder<InstallWorker>().setInitialDelay(minutes, TimeUnit.MINUTES).build()
        workManager.enqueueUniqueWork(INSTALL, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelPendingInstall() {
        workManager.cancelUniqueWork(INSTALL)
    }

    override fun retryInstall(minutes: Long) {
        val request = OneTimeWorkRequestBuilder<InstallWorker>().setInitialDelay(minutes, TimeUnit.MINUTES).build()
        workManager.enqueueUniqueWork(RETRY, ExistingWorkPolicy.REPLACE, request)
    }

    /** Unique work names, timings and the keys of the manual check's outcome. */
    companion object {
        /** The check about every 12 hours. */
        const val PERIODIC = "app-update"

        /** The check at app start. */
        const val AT_START = "app-update-start"

        /** The user's "Check for updates". */
        const val MANUAL = "app-update-manual"

        /** A delayed install attempt after the user left the app. */
        const val INSTALL = "app-update-install"

        /** A later install attempt, because the app was in use. */
        const val RETRY = "app-update-retry"

        /** How long a manual request that WorkManager has not listed yet shows as running. */
        private const val JUST_REQUESTED_MILLIS = 10_000L

        /** Hours between automatic checks. */
        const val PERIOD_HOURS = 12L

        internal const val KEY_MANUAL = "manual"
        private const val KEY_OUTCOME = "outcome"
        private const val KEY_VERSION = "version"
        private const val KEY_REASON = "reason"
        private const val READY = "ready"
        private const val UP_TO_DATE = "up_to_date"

        /** Automatic checks download only over an unmetered network and not on a low battery. */
        val AUTOMATIC_CONSTRAINTS: Constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()

        internal fun CheckOutcome.toData(): Data = when (this) {
            CheckOutcome.UpToDate -> workDataOf(KEY_OUTCOME to UP_TO_DATE)
            is CheckOutcome.Ready -> workDataOf(KEY_OUTCOME to READY, KEY_VERSION to version.toString())
            is CheckOutcome.Failed -> workDataOf(KEY_REASON to reason.name)
        }

        internal fun Data.toOutcome(): CheckOutcome {
            val version = getString(KEY_VERSION)?.let(ReleaseVersion::parse)
            val reason = CheckFailure.entries.firstOrNull { it.name == getString(KEY_REASON) }
            return when {
                getString(KEY_OUTCOME) == UP_TO_DATE -> CheckOutcome.UpToDate
                version != null -> CheckOutcome.Ready(version)
                else -> CheckOutcome.Failed(reason ?: CheckFailure.SERVER)
            }
        }
    }
}

/** Looks for an update, and installs a ready update once nobody uses the app, if automatic updates are on. */
class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val components = (applicationContext as UpdateComponentsProvider).updateComponents
        val manual = inputData.getBoolean(UpdateScheduler.KEY_MANUAL, false)
        val outcome = try {
            components.check.run(manual)
        } catch (failure: IOException) {
            recordUpdateError(applicationContext, failure)
            CheckOutcome.Failed(CheckFailure.STORAGE)
        }
        // Also after a manual check: once the user has left the app, a confirmation Android needs is offered by
        // notification. The installer does nothing on its own while automatic updates are off.
        try {
            if (outcome is CheckOutcome.Ready) components.installer.installWhenIdle()
        } catch (failure: IOException) {
            // The check's outcome still counts; the next attempt installs.
            recordUpdateError(applicationContext, failure)
        }
        // Failures are not retried: the next periodic check tries again (design D4).
        return with(UpdateScheduler) { Result.success(outcome.toData()) }
    }
}

/** A delayed attempt to install the ready update (design D5). */
class InstallWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        try {
            (applicationContext as UpdateComponentsProvider).updateComponents.installer.installWhenIdle()
        } catch (failure: IOException) {
            // The updater's state cannot be read; the next check or leave tries again.
            recordUpdateError(applicationContext, failure)
        }
        return Result.success()
    }
}
