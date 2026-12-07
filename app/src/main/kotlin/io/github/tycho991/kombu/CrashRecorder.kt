package io.github.tycho991.kombu

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.data.errors.ErrorLogStore

/**
 * Records an uncaught exception as a crash in the error log, then hands it to the [previous] handler, so that Android
 * still shows its crash dialog and ends the process (spec error-log, "The log survives a restart and a crash", design
 * D7 of in-app-bug-reporter).
 *
 * It writes synchronously through a store of its own, made by [store] without the [AppContainer], which may itself be
 * what failed. Its own failures are swallowed: the previous handler runs in any case.
 */
internal class CrashRecorder(
    private val store: () -> ErrorLogStore,
    private val previous: Thread.UncaughtExceptionHandler?,
    private val clock: () -> Long = System::currentTimeMillis,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            store().record(ErrorEntry.of(throwable, Area.APP, clock(), crash = true))
        } catch (
            // Justified: anything may fail while the process dies, and recording must never hide the crash.
            @Suppress("TooGenericExceptionCaught") ignored: Throwable,
        ) {
            // Best effort: the previous handler below still runs.
        }
        previous?.uncaughtException(thread, throwable)
    }

    /** Installing the recorder. */
    companion object {
        /**
         * Installs a recorder as the default handler in front of the current one. A recorder installed before, such
         * as by an earlier application object in tests, is replaced rather than chained.
         */
        fun install(store: () -> ErrorLogStore) {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            val previous = (current as? CrashRecorder)?.previous ?: current
            Thread.setDefaultUncaughtExceptionHandler(CrashRecorder(store, previous))
        }
    }
}
