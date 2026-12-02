package io.github.tycho991.kombu.update

import io.github.tycho991.kombu.releaseclient.DownloadResult
import io.github.tycho991.kombu.releaseclient.LatestRelease
import io.github.tycho991.kombu.releaseclient.ReleaseApk
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseClient
import io.github.tycho991.kombu.releaseclient.ReleaseFailure
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Where releases come from; [ReleaseClient] in the app, a fake in tests. */
interface Releases {
    /** The latest release of [channel]. */
    suspend fun latest(channel: ReleaseChannel): LatestRelease

    /** Downloads [apk] to [target]. */
    suspend fun download(apk: ReleaseApk, target: File): DownloadResult
}

/** [Releases] from GitHub through [client]. */
class GitHubReleases(private val client: ReleaseClient) : Releases {
    override suspend fun latest(channel: ReleaseChannel): LatestRelease = client.latest(channel)

    override suspend fun download(apk: ReleaseApk, target: File): DownloadResult = client.download(apk, target)
}

/** Why a check found no update to install. */
enum class CheckFailure {
    /** No network, or it broke off. */
    NETWORK,

    /** The release server refused because of its rate limit. */
    LIMITED,

    /** The release server answered with an error. */
    SERVER,

    /** The download did not match the published digest. */
    DAMAGED,

    /** Kombu could not store the update's state on the phone. */
    STORAGE,
}

/** The outcome of one check (spec "Version and update controls"). */
sealed interface CheckOutcome {
    /** No newer release of the channel. */
    data object UpToDate : CheckOutcome

    /** [version] is downloaded, verified and ready to install. */
    data class Ready(val version: ReleaseVersion) : CheckOutcome

    /** The check failed for [reason]. */
    data class Failed(val reason: CheckFailure) : CheckOutcome
}

/**
 * One look for an update (design D4 of app-updates, steps 1–3): asks [releases] for the latest release of the
 * chosen channel, and downloads it into [directory] when its code is higher than [installedCode]. A version Android
 * refused is skipped on automatic checks. Files of other versions in [directory] are deleted.
 *
 * Checks run one at a time, because the periodic, the start and the manual check may overlap and share [directory].
 * Changes of the ready update happen under [lock], which the installer, its results and the updater's cleanups
 * share; it is held only briefly, never across a network call.
 */
class UpdateCheck(
    private val releases: Releases,
    private val preferences: UpdatePreferences,
    private val directory: File,
    private val installedCode: Long,
    /** Held while the ready update changes; the installer and its results get the same lock. */
    val lock: Mutex,
    /** Takes back what is under way for a dropped update: [UpdateInstaller.withdraw] in the app. */
    private val withdraw: () -> Unit = {},
) {
    private val checks = Mutex()

    /** Looks once; [manual] for the user's "Check for updates", which also retries a rejected version. */
    suspend fun run(manual: Boolean): CheckOutcome = checks.withLock { look(manual) }

    private suspend fun look(manual: Boolean): CheckOutcome {
        val latest = releases.latest(preferences.channel.first())
        return outcome(latest, manual)
    }

    private suspend fun outcome(latest: LatestRelease, manual: Boolean): CheckOutcome = when (latest) {
        is LatestRelease.Failed -> CheckOutcome.Failed(latest.reason.toCheckFailure())

        // For example, the APK of a new release is still being uploaded: a ready update stays.
        LatestRelease.NoRelease -> lock.withLock {
            val ready = preferences.ready.first()?.takeIf { it.file.isFile && it.version.code > installedCode }
            if (ready == null) discardReady()
            ready?.let { CheckOutcome.Ready(it.version) } ?: CheckOutcome.UpToDate
        }

        is LatestRelease.Available -> consider(latest, manual)
    }

    private suspend fun consider(latest: LatestRelease.Available, manual: Boolean): CheckOutcome {
        val release = latest.takeIf {
            it.version.code > installedCode && (manual || preferences.rejected.first() != it.version)
        }
        if (release == null) {
            lock.withLock { discardReady() }
            return CheckOutcome.UpToDate
        }
        return when (decide(release)) {
            Decision.LOOK_AGAIN -> look(manual)
            Decision.KEEP -> CheckOutcome.Ready(release.version)
            Decision.DOWNLOAD -> download(release, manual)
        }
    }

    /** What to do with [release], given the ready update and the channel; drops what is no longer wanted. */
    private suspend fun decide(release: LatestRelease.Available): Decision = lock.withLock {
        val ready = preferences.ready.first()
        // A dev release is neither kept nor downloaded once the user chose Stable meanwhile: look again on Stable,
        // where a ready stable update is still valid.
        val optedOut = !release.version.isStable && preferences.channel.first() == ReleaseChannel.STABLE
        when {
            optedOut -> {
                if (ready?.version?.isStable != true) discardReady()
                Decision.LOOK_AGAIN
            }

            ready?.version == release.version && ready.file.isFile -> Decision.KEEP

            else -> {
                discardReady()
                Decision.DOWNLOAD
            }
        }
    }

    private suspend fun download(release: LatestRelease.Available, manual: Boolean): CheckOutcome {
        directory.mkdirs()
        val target = File(directory, release.apk.name)
        return when (val result = releases.download(release.apk, target)) {
            // Dropped because the user chose Stable meanwhile: look again on Stable.
            DownloadResult.Downloaded -> store(release.version, target) ?: look(manual)

            DownloadResult.Mismatch -> CheckOutcome.Failed(CheckFailure.DAMAGED)

            is DownloadResult.Failed -> CheckOutcome.Failed(result.reason.toCheckFailure())
        }
    }

    /** Stores the download as ready; null if the user chose Stable for a dev version while it downloaded. */
    private suspend fun store(version: ReleaseVersion, file: File): CheckOutcome? = lock.withLock {
        if (!version.isStable && preferences.channel.first() == ReleaseChannel.STABLE) {
            file.delete()
            null
        } else {
            preferences.setReady(ReadyUpdate(version, file))
            CheckOutcome.Ready(version)
        }
    }

    /** Under [lock]: forgets the ready update, takes back what is under way for it, and deletes the downloads. */
    private suspend fun discardReady() = withContext(NonCancellable) {
        // Withdrawn first and not cancellable, so that a stopped check cannot leave a dropped update confirmable.
        if (preferences.ready.first() != null) {
            withdraw()
            preferences.clearReady()
        }
        directory.listFiles()?.forEach(File::delete)
    }
}

/** What a check does with the latest release. */
private enum class Decision { KEEP, DOWNLOAD, LOOK_AGAIN }

private fun ReleaseFailure.toCheckFailure(): CheckFailure = when (this) {
    ReleaseFailure.NETWORK -> CheckFailure.NETWORK
    ReleaseFailure.LIMITED -> CheckFailure.LIMITED
    ReleaseFailure.SERVER -> CheckFailure.SERVER
    ReleaseFailure.STORAGE -> CheckFailure.STORAGE
}
