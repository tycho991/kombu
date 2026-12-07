package io.github.tycho991.kombu

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorKind
import io.github.tycho991.kombu.data.errors.ErrorLogStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Task 4.4 of in-app-bug-reporter: the crash handler (design D7). */
@RunWith(AndroidJUnit4::class)
class CrashRecorderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val handed = mutableListOf<Throwable>()
    private val previous = Thread.UncaughtExceptionHandler { _, throwable -> handed += throwable }
    private val crash = IllegalStateException("Recipe 'Linsensuppe' on cloud.example.org")

    @Test
    fun theCrashIsOnDiskAndThePreviousHandlerRuns() {
        CrashRecorder({ errorLogStore(context) }, previous) { 5_000L }.uncaughtException(Thread.currentThread(), crash)

        val entry = ErrorLogStore(File(context.noBackupFilesDir, ErrorLogStore.FILE_NAME)).newestCrash()
        assertEquals(5_000L, entry?.time)
        assertEquals(Area.APP, entry?.area)
        assertEquals(listOf("java.lang.IllegalStateException"), (entry?.kind as ErrorKind.Crash).classes)
        assertTrue(entry.frames.isNotEmpty())
        assertEquals(listOf<Throwable>(crash), handed)
    }

    @Test
    fun aFailingStoreStillCallsThePreviousHandler() {
        CrashRecorder({ error("no store") }, previous).uncaughtException(Thread.currentThread(), crash)

        assertEquals(listOf<Throwable>(crash), handed)
    }

    @Test
    fun anUnwritableLogStillCallsThePreviousHandler() {
        val blocked = File(context.cacheDir, "blocked").apply { writeText("a file, not a directory") }
        val store = ErrorLogStore(File(blocked, ErrorLogStore.FILE_NAME))

        CrashRecorder({ store }, previous).uncaughtException(Thread.currentThread(), crash)

        assertEquals(listOf<Throwable>(crash), handed)
    }

    @Test
    fun installingTwiceKeepsOneRecorderInFrontOfTheOriginalHandler() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler(previous)
            CrashRecorder.install { errorLogStore(context) }
            CrashRecorder.install { errorLogStore(context) }

            Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Thread.currentThread(), crash)

            assertEquals(listOf<Throwable>(crash), handed)
            assertEquals(1, errorLogStore(context).entries().size)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    @Test
    fun theApplicationInstallsTheRecorder() {
        assertTrue(context is KombuApplication)
        assertTrue(Thread.getDefaultUncaughtExceptionHandler() is CrashRecorder)
    }
}
