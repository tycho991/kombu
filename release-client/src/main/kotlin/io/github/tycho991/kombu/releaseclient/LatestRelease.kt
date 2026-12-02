package io.github.tycho991.kombu.releaseclient

/** The releases an installed copy of Kombu follows (spec app-updates, "Update channel"). */
public enum class ReleaseChannel {
    /** Only stable releases. */
    STABLE,

    /** Stable releases and dev pre-releases. */
    DEV,
}

/** The APK of a release, as GitHub publishes it. */
public data class ReleaseApk(
    /** The asset's file name, `kombu-<version>.apk`. */
    val name: String,
    /** Where to download it. */
    val url: String,
    /** Its size in bytes. */
    val size: Long,
    /** Its SHA-256 digest that GitHub publishes, as 64 lowercase hex digits. */
    val sha256: String,
)

/** Why a request to the release server failed. */
public enum class ReleaseFailure {
    /** No connection, or the connection broke off. */
    NETWORK,

    /** The server refused because of its rate limit. */
    LIMITED,

    /** The server answered with an error or with something that is not a release. */
    SERVER,

    /** The phone has no room for the download. */
    STORAGE,
}

/** The answer to "what is the latest release of this channel?" (spec app-updates, "Looking for updates"). */
public sealed interface LatestRelease {
    /** The latest release is [version], with its [apk]. */
    public data class Available(val version: ReleaseVersion, val apk: ReleaseApk) : LatestRelease

    /** There is no usable release: none at all, or the latest has no APK for Kombu or no digest. */
    public data object NoRelease : LatestRelease

    /** The question could not be answered, for [reason]. */
    public data class Failed(val reason: ReleaseFailure) : LatestRelease
}

/** The outcome of downloading a release's APK (spec app-updates, "Downloading and verifying an update"). */
public sealed interface DownloadResult {
    /** The APK is complete and matches its size and digest. */
    public data object Downloaded : DownloadResult

    /** The downloaded bytes do not match the published size or digest; nothing was kept. */
    public data object Mismatch : DownloadResult

    /** The download failed for [reason]; nothing was kept. */
    public data class Failed(val reason: ReleaseFailure) : DownloadResult
}
