package io.github.tycho991.kombu.update

import io.github.tycho991.kombu.releaseclient.DownloadResult
import io.github.tycho991.kombu.releaseclient.LatestRelease
import io.github.tycho991.kombu.releaseclient.ReleaseApk
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseClient
import io.github.tycho991.kombu.releaseclient.ReleaseFailure
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * refused is skipped on automatic checks. Files of other versions in [directory] are deleted. Checks run one at a
 * time under [lock], because the periodic, the start and the manual check may overlap and share [directory].
 */
class UpdateCheck(
    private val releases: Releases,
    private val preferences: UpdatePreferences,
    private val directory: File,
    private val installedCode: Long,
    /** Held while the ready update changes; the installer, its results and the updater's cleanups share it. */
    val lock: Mutex = Mutex(),
) {
    /** Looks once; [manual] for the user's "Check for updates", which also retries a rejected version. */
    suspend fun run(manual: Boolean): CheckOutcome = lock.withLock { look(manual) }

    private suspend fun look(manual: Boolean): CheckOutcome {
        val latest = releases.latest(preferences.channel.first())
        if (latest is LatestRelease.Failed) return CheckOutcome.Failed(latest.reason.toCheckFailure())
        val release = (latest as? LatestRelease.Available)?.takeIf {
            it.version.code > installedCode && (manual || preferences.rejected.first() != it.version)
        }
        val ready = preferences.ready.first()
        return when {
            release == null -> {
                discardReady()
                CheckOutcome.UpToDate
            }

            ready?.version == release.version && ready.file.isFile -> CheckOutcome.Ready(release.version)

            else -> download(release)
        }
    }

    private suspend fun download(release: LatestRelease.Available): CheckOutcome {
        discardReady()
        directory.mkdirs()
        val target = File(directory, release.apk.name)
        return when (val result = releases.download(release.apk, target)) {
            DownloadResult.Downloaded -> {
                preferences.setReady(ReadyUpdate(release.version, target))
                CheckOutcome.Ready(release.version)
            }

            DownloadResult.Mismatch -> CheckOutcome.Failed(CheckFailure.DAMAGED)

            is DownloadResult.Failed -> CheckOutcome.Failed(result.reason.toCheckFailure())
        }
    }

    private suspend fun discardReady() {
        preferences.clearReady()
        directory.listFiles()?.forEach(File::delete)
    }
}

private fun ReleaseFailure.toCheckFailure(): CheckFailure = when (this) {
    ReleaseFailure.NETWORK -> CheckFailure.NETWORK
    ReleaseFailure.LIMITED -> CheckFailure.LIMITED
    ReleaseFailure.SERVER -> CheckFailure.SERVER
}
