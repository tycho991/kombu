package io.github.tycho991.kombu.data.errors

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.ProblemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class ErrorLogStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, "no_backup/${ErrorLogStore.FILE_NAME}")

    private fun entry(time: Long) = ErrorEntry.problem(ProblemKind.OFFLINE, Area.SHOPPING, time)

    @Test
    fun entriesSurviveANewStore() {
        ErrorLogStore(file).record(entry(1))
        ErrorLogStore(file).record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 2, crash = true))

        val store = ErrorLogStore(file)
        assertEquals(listOf(1L, 2L), store.entries().map { it.time })
        assertEquals(2L, store.newestCrash()?.time)
        assertEquals(listOf(file.name), file.parentFile?.list()?.toList())
    }

    @Test
    fun aBrokenFileGivesAnEmptyLogAndIsDeleted() {
        file.parentFile?.mkdirs()
        file.writeText("{ not json")

        val store = ErrorLogStore(file)
        assertEquals(emptyList<ErrorEntry>(), store.entries())
        assertNull(store.newestCrash())
        assertFalse(file.exists())

        store.record(entry(3))
        assertEquals(listOf(3L), store.entries().map { it.time })
    }

    @Test
    fun aFileThatCannotBeReadNowIsKept() {
        val store = ErrorLogStore(file)
        store.record(entry(1))
        file.setReadable(false)

        assertEquals(emptyList<ErrorEntry>(), store.entries())
        assertFalse(store.record(entry(2)))

        file.setReadable(true)
        assertEquals(listOf(1L), store.entries().map { it.time })
    }

    @Test
    fun noFileGivesAnEmptyLog() {
        assertEquals(emptyList<ErrorEntry>(), ErrorLogStore(file).entries())
        assertFalse(file.exists())
    }

    @Test
    fun fiftyOneRecordsKeepTheNewestFifty() {
        val store = ErrorLogStore(file)
        repeat(51) { store.record(entry(it.toLong())) }

        assertEquals((1L..50L).toList(), store.entries().map { it.time })
    }

    @Test
    fun concurrentRecordsFromTwoStoresLoseNothing() {
        val start = CountDownLatch(1)
        val threads = listOf(0L, 100L).map { offset ->
            val store = ErrorLogStore(file)
            thread {
                start.await()
                repeat(20) { store.record(entry(offset + it)) }
            }
        }
        start.countDown()
        threads.forEach(Thread::join)

        assertEquals(((0L..19L) + (100L..119L)).toSet(), ErrorLogStore(file).entries().map { it.time }.toSet())
    }
}
