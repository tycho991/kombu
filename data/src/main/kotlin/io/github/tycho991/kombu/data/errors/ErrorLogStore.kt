package io.github.tycho991.kombu.data.errors

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.ErrorLog
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The error log on the device (spec error-log, design D7 of in-app-bug-reporter): one small JSON [file].
 *
 * The app passes a file in `noBackupFilesDir`, which Android never backs up or transfers. Every call is synchronous
 * and holds one lock shared by all stores, so that the crash handler's own store and the app's store never lose an
 * entry to each other, and a crash is on disk before the process ends. Writes go to a temporary file that is renamed
 * into place. A file that cannot be read gives an empty log and is deleted.
 *
 * @param clock the time in epoch milliseconds, for [caught].
 */
class ErrorLogStore(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    /**
     * Records [throwable], caught where Kombu gives up an action in [area], with its classes and Kombu's own frames
     * but never its message; `false` when it could not be stored.
     */
    fun caught(throwable: Throwable, area: Area): Boolean = record(ErrorEntry.of(throwable, area, clock()))

    /**
     * Adds [entry] as the newest; the oldest entries beyond [ErrorLog.MAX_ENTRIES] are dropped. Recording an error
     * never causes one: when the file cannot be written, the entry is lost and the result is `false`.
     */
    fun record(entry: ErrorEntry): Boolean = synchronized(LOCK) {
        try {
            write(read() + entry)
            true
        } catch (
            // Swallowed on purpose: the log is a diagnostic aid, and a full or broken disk must not stop the action
            // whose error is being recorded.
            @Suppress("SwallowedException") failed: IOException,
        ) {
            false
        }
    }

    /** The entries, oldest first. */
    fun entries(): List<ErrorEntry> = synchronized(LOCK) { read().entries }

    /** The newest crash in the log, or `null`. */
    fun newestCrash(): ErrorEntry? = synchronized(LOCK) { read().newestCrash }

    private fun read(): ErrorLog {
        val text = try {
            file.takeIf(File::isFile)?.readText()
        } catch (
            // Swallowed on purpose: a file that cannot be read holds nothing usable, so it counts as empty.
            @Suppress("SwallowedException") unreadable: IOException,
        ) {
            ""
        }
        val log = text?.let(ErrorLog::decode) ?: ErrorLog()
        if (text != null && log.entries.isEmpty()) file.delete()
        return log
    }

    private fun write(log: ErrorLog) {
        val directory = checkNotNull(file.absoluteFile.parentFile)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create $directory")
        val temporary = File.createTempFile("${file.name}-", ".tmp", directory)
        try {
            temporary.writeText(log.encode())
            moveIntoPlace(temporary, file)
        } finally {
            temporary.delete()
        }
    }

    private fun moveIntoPlace(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (ignored: AtomicMoveNotSupportedException) {
            // Same directory, so this only happens on unusual file systems; a plain replace is the best left.
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** The lock and the file name. */
    companion object {
        /** The name of the log file in `noBackupFilesDir`. */
        const val FILE_NAME: String = "error-log.json"

        private val LOCK = Any()
    }
}
