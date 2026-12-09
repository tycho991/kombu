package io.github.tycho991.kombu.bugreport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

/** Task 1.3 of in-app-bug-reporter: an error log entry (spec error-log, "Contents of an entry", design D7). */
class ErrorEntryTest {
    private fun frame(className: String, line: Int) = StackTraceElement(className, "run", "File.kt", line)

    @Test
    fun `only frames in Kombu's own code, at most eight, also from causes`() {
        val cause = IOException("x").apply {
            stackTrace = arrayOf(
                frame("okhttp3.internal.Call", 1),
                frame("io.github.tycho991.kombu.sync.SyncRunner", 20),
            )
        }
        val thrown = IllegalStateException("y", cause).apply {
            stackTrace = Array(9) { frame("io.github.tycho991.kombu.data.Repo$it", it + 1) } +
                frame("java.lang.Thread", 5)
        }

        val entry = ErrorEntry.of(thrown, Area.HOUSEHOLD, time = 1_000)

        assertEquals(8, entry.frames.size)
        assertTrue(entry.frames.all { it.startsWith("io.github.tycho991.kombu.") }, "${entry.frames}")
        assertEquals("io.github.tycho991.kombu.data.Repo0.run(File.kt:1)", entry.frames.first())
        assertEquals(
            ErrorKind.Caught(listOf("java.lang.IllegalStateException", "java.io.IOException")),
            entry.kind,
        )
        assertFalse(entry.crash)
    }

    @Test
    fun `frames of a cause come after the exception's own`() {
        val cause = IOException().apply { stackTrace = arrayOf(frame("io.github.tycho991.kombu.sync.Sync", 3)) }
        val thrown = RuntimeException(cause).apply { stackTrace = arrayOf(frame("io.github.tycho991.kombu.A", 1)) }

        val entry = ErrorEntry.of(thrown, Area.APP, time = 1, crash = true)

        assertEquals(
            listOf("io.github.tycho991.kombu.A.run(File.kt:1)", "io.github.tycho991.kombu.sync.Sync.run(File.kt:3)"),
            entry.frames,
        )
        assertTrue(entry.crash)
        assertTrue(entry.kind is ErrorKind.Crash)
    }

    @Test
    fun `at most five causes, also when they form a loop`() {
        var thrown: Throwable = IOException()
        repeat(7) { thrown = RuntimeException(thrown) }
        val looping = RuntimeException()
        val other = IllegalStateException(looping)
        looping.initCause(other)

        assertEquals(6, (ErrorEntry.of(thrown, Area.APP, 1).kind as ErrorKind.Caught).classes.size)
        assertEquals(
            listOf("java.lang.RuntimeException", "java.lang.IllegalStateException"),
            (ErrorEntry.of(looping, Area.APP, 1).kind as ErrorKind.Caught).classes,
        )
    }

    @Test
    fun `a frame without a file name`() {
        val thrown = RuntimeException().apply {
            stackTrace = arrayOf(StackTraceElement("io.github.tycho991.kombu.A", "go", null, -2))
        }

        assertEquals(
            listOf("io.github.tycho991.kombu.A.go(Unknown Source:-2)"),
            ErrorEntry.of(thrown, Area.APP, 1).frames,
        )
    }

    @Test
    fun `a problem with status 503`() {
        val entry = ErrorEntry.problem(ProblemKind.SERVER_ERROR, Area.RECIPES, time = 5, status = 503)

        assertEquals(ErrorEntry(5, Area.RECIPES, ErrorKind.Problem(ProblemKind.SERVER_ERROR, 503)), entry)
        assertTrue(entry.frames.isEmpty())
    }

    @Test
    fun `no message of an exception or its causes reaches the stored entry`() {
        val cause = java.net.UnknownHostException("Unable to resolve host \"cloud.example.org\"")
        val thrown = IllegalArgumentException("Lentil soup has no steps", cause)

        val stored = (ErrorLog() + ErrorEntry.of(thrown, Area.RECIPES, 1)).encode()

        assertFalse("cloud.example.org" in stored, stored)
        assertFalse("Lentil soup" in stored, stored)
        assertTrue("java.net.UnknownHostException" in stored, stored)
    }
}
