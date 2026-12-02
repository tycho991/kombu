package io.github.tycho991.kombu.update

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.update.UpdateScheduler.Companion.toData
import io.github.tycho991.kombu.update.UpdateScheduler.Companion.toOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/** Tasks 4.2 and 4.3 of app-updates: the scheduled work, its constraints, and the workers. */
@RunWith(RobolectricTestRunner::class)
class UpdateSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: UpdateScheduler

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        scheduler = UpdateScheduler(workManager)
    }

    private fun infos(name: String): List<WorkInfo> = workManager.getWorkInfosForUniqueWork(name).get()

    @Test
    fun `automatic checks over an unmetered network, kept when started again`() {
        scheduler.startAutomatic()
        val periodic = infos(UpdateScheduler.PERIODIC).single()
        scheduler.startAutomatic()

        assertEquals(periodic.id, infos(UpdateScheduler.PERIODIC).single().id)
        assertEquals(NetworkType.UNMETERED, periodic.constraints.requiredNetworkType)
        assertTrue(periodic.constraints.requiresBatteryNotLow())
        assertEquals(12 * 60 * 60 * 1000L, periodic.periodicityInfo!!.repeatIntervalMillis)
        val atStart = infos(UpdateScheduler.AT_START).single()
        assertEquals(NetworkType.UNMETERED, atStart.constraints.requiredNetworkType)
    }

    @Test
    fun `stopping cancels the automatic checks`() {
        scheduler.startAutomatic()
        scheduler.stopAutomatic()

        assertEquals(WorkInfo.State.CANCELLED, infos(UpdateScheduler.PERIODIC).single().state)
        assertEquals(WorkInfo.State.CANCELLED, infos(UpdateScheduler.AT_START).single().state)
    }

    @Test
    fun `the manual check needs no particular network, so that offline it fails at once`() = runBlocking {
        scheduler.checkNow()

        assertEquals(NetworkType.NOT_REQUIRED, infos(UpdateScheduler.MANUAL).single().constraints.requiredNetworkType)
        assertEquals(ManualCheck.Running, scheduler.manual.first())
    }

    @Test
    fun `a manual check runs from the tap on, before WorkManager lists it`() = runBlocking {
        scheduler.checkNow()

        assertEquals(ManualCheck.Running, scheduler.manual.first())
        workManager.cancelUniqueWork(UpdateScheduler.MANUAL).result.get()
        assertEquals(ManualCheck.Idle, scheduler.manual.first())
    }

    @Test
    fun `a manual check from before the app started counts only while it runs`() = runBlocking {
        scheduler.checkNow()
        assertEquals(ManualCheck.Running, UpdateScheduler(workManager).manual.first())

        workManager.cancelUniqueWork(UpdateScheduler.MANUAL).result.get()

        assertEquals(ManualCheck.Idle, UpdateScheduler(workManager).manual.first())
    }

    @Test
    fun `returning to the app keeps the retry of an install that waited for it`() {
        scheduler.retryInstall(15)
        scheduler.cancelPendingInstall()

        assertTrue(infos(UpdateScheduler.RETRY).single().state == WorkInfo.State.ENQUEUED)
    }

    @Test
    fun `an install attempt replaces the earlier one and can be dropped`() {
        scheduler.installLater(15)
        val first = infos(UpdateScheduler.INSTALL).single().id
        scheduler.installLater(1)

        assertTrue(infos(UpdateScheduler.INSTALL).any { it.id != first && it.state == WorkInfo.State.ENQUEUED })
        scheduler.cancelPendingInstall()
        assertTrue(infos(UpdateScheduler.INSTALL).all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun `outcomes survive the work data`() {
        val outcomes = listOf(
            CheckOutcome.UpToDate,
            CheckOutcome.Ready(ReleaseVersion(0, 3, 0, 2)),
            CheckOutcome.Failed(CheckFailure.LIMITED),
            CheckOutcome.Failed(CheckFailure.DAMAGED),
        )

        assertEquals(outcomes, outcomes.map { it.toData().toOutcome() })
    }

    @Test
    fun `no manual check yet`() = runBlocking {
        assertEquals(ManualCheck.Idle, scheduler.manual.first())
    }

    /** The workers, with the updater's parts from a context that provides them. */
    class Workers {
        private val directory: File = Files.createTempDirectory("workers").toFile()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val preferences = updatePreferences(directory, scope)
        private val releases = FakeReleases()
        private val installs = mutableListOf<String>()
        private val components = object : UpdateComponents {
            override val check = UpdateCheck(
                releases,
                preferences,
                File(directory, "apks"),
                ReleaseVersion(0, 2, 0).code,
                Mutex(),
            )
            override val installer = IdleInstaller { installs += "installWhenIdle" }
            override val results get() = error("not used")
        }
        private val base: Context = ApplicationProvider.getApplicationContext()
        private val context = object : ContextWrapper(base), UpdateComponentsProvider {
            override val updateComponents: UpdateComponents get() = components

            override fun getApplicationContext(): Context = this
        }

        fun close() {
            scope.cancel()
            directory.deleteRecursively()
        }

        fun runCheck(manual: Boolean): ListenableWorker.Result = runBlocking {
            TestListenableWorkerBuilder<UpdateCheckWorker>(context)
                .setInputData(androidx.work.workDataOf(UpdateScheduler.KEY_MANUAL to manual))
                .build()
                .doWork()
        }

        fun runInstall(): ListenableWorker.Result = runBlocking {
            TestListenableWorkerBuilder<InstallWorker>(context).build().doWork()
        }

        fun release(text: String) {
            releases.latest[ReleaseChannel.STABLE] = available(text)
        }

        val installCalls: List<String> get() = installs
    }

    private val workers = Workers()

    @After
    fun closeWorkers() {
        workers.close()
    }

    @Test
    fun `an automatic check hands a ready update to the installer`() {
        workers.release("0.3.0")

        val result = workers.runCheck(manual = false)

        assertEquals(
            CheckOutcome.Ready(ReleaseVersion(0, 3, 0)),
            (result as ListenableWorker.Result.Success).outputData.toOutcome(),
        )
        assertEquals(listOf("installWhenIdle"), workers.installCalls)
    }

    @Test
    fun `a manual check reports the ready update and hands it to the installer`() {
        workers.release("0.3.0")

        val result = workers.runCheck(manual = true)

        assertEquals(
            CheckOutcome.Ready(ReleaseVersion(0, 3, 0)),
            (result as ListenableWorker.Result.Success).outputData.toOutcome(),
        )
        assertEquals(listOf("installWhenIdle"), workers.installCalls)
    }

    @Test
    fun `turning automatic updates off also drops pending install attempts`() {
        scheduler.startAutomatic()
        scheduler.installLater(1)
        scheduler.retryInstall(15)

        scheduler.stopAutomatic()

        assertTrue(infos(UpdateScheduler.INSTALL).all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(infos(UpdateScheduler.RETRY).all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun `nothing to install when up to date, and failures are not retried`() {
        assertEquals(
            CheckOutcome.UpToDate,
            (workers.runCheck(manual = false) as ListenableWorker.Result.Success).outputData.toOutcome(),
        )
        assertEquals(emptyList<String>(), workers.installCalls)
    }

    @Test
    fun `the install worker asks the installer`() {
        assertTrue(workers.runInstall() is ListenableWorker.Result.Success)
        assertEquals(listOf("installWhenIdle"), workers.installCalls)
    }
}
