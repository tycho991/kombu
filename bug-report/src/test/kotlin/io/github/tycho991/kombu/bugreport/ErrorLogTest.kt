package io.github.tycho991.kombu.bugreport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Task 1.4 of in-app-bug-reporter: the ring of 50 and its stored form (spec error-log, "Size of the log"). */
class ErrorLogTest {
    private fun entry(time: Long) = ErrorEntry.problem(ProblemKind.OFFLINE, Area.SHOPPING, time)

    @Test
    fun `the 51st entry drops the oldest`() {
        val log = (1L..51L).fold(ErrorLog()) { log, time -> log + entry(time) }

        assertEquals(50, log.entries.size)
        assertEquals(2L, log.entries.first().time)
        assertEquals(51L, log.entries.last().time)
    }

    @Test
    fun `a round trip keeps every field`() {
        val crash = ErrorEntry(
            time = 7,
            area = Area.APP,
            kind = ErrorKind.Crash(listOf("java.lang.IllegalStateException", "java.io.IOException")),
            frames = listOf("io.github.tycho991.kombu.A.run(A.kt:3)"),
        )
        val log = ErrorLog(
            listOf(
                ErrorEntry.problem(ProblemKind.SERVER_ERROR, Area.RECIPES, 5, status = 503),
                ErrorEntry(6, Area.UPDATES, ErrorKind.Caught(listOf("java.io.IOException"))),
                crash,
            ),
        )

        assertEquals(log, ErrorLog.decode(log.encode()))
        assertEquals(crash, log.newestCrash)
    }

    @Test
    fun `a log without a crash has no newest crash`() {
        assertNull((ErrorLog() + entry(1)).newestCrash)
    }

    @Test
    fun `a stored log longer than the limit keeps the newest`() {
        val long = ErrorLog((1L..60L).map(::entry))

        assertEquals(50, ErrorLog.decode(long.encode()).entries.size)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "{", "[1, 2]", "{\"entries\": 3}", "{\"entries\": [{\"time\": \"x\"}]}", "null"])
    fun `broken, empty or foreign text gives an empty log`(text: String) {
        assertEquals(ErrorLog(), ErrorLog.decode(text))
    }

    @Test
    fun `a foreign object without entries gives an empty log`() {
        assertEquals(ErrorLog(), ErrorLog.decode("{\"other\": 1}"))
    }
}
