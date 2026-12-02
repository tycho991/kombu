package io.github.tycho991.kombu.releaseclient

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Reads Kombu's releases from the GitHub REST API and downloads their APKs (design D3 of app-updates). Requests
 * carry no credentials and no account or device data, only a `User-Agent` of `Kombu`.
 *
 * @param repository the repository whose releases count, `owner/name`.
 * @param apiBase the API's base address; tests point it at a local server.
 */
public class ReleaseClient(
    private val http: OkHttpClient,
    private val repository: String,
    private val apiBase: HttpUrl = "https://api.github.com/".toHttpUrl(),
) {
    /**
     * The latest release of [channel]. For [ReleaseChannel.STABLE] this is GitHub's latest release, which is never a
     * draft or pre-release, and its tag must name a stable version. For [ReleaseChannel.DEV] it is the highest
     * version among the recent releases that are not drafts, stable or dev. A release without the APK
     * `kombu-<version>.apk` or without its digest counts as [LatestRelease.NoRelease].
     */
    public suspend fun latest(channel: ReleaseChannel): LatestRelease {
        val path = when (channel) {
            ReleaseChannel.STABLE -> "releases/latest"
            ReleaseChannel.DEV -> "releases?per_page=$RECENT_RELEASES"
        }
        val request = apiRequest(apiBase.resolve("repos/$repository/$path") ?: return failed(ReleaseFailure.SERVER))
        return try {
            withContext(Dispatchers.IO) {
                http.newCall(request).executeAsync().use { response -> read(response, channel) }
            }
        } catch (_: IOException) {
            failed(ReleaseFailure.NETWORK)
        }
    }

    /**
     * Downloads [apk] to [target], checking its size and SHA-256 digest while streaming. The bytes go to
     * `<target>.part` first and replace [target] only when they match; on any other outcome neither file is left.
     */
    public suspend fun download(apk: ReleaseApk, target: File): DownloadResult = withContext(Dispatchers.IO) {
        val partial = File(target.path + PARTIAL_SUFFIX)
        // A full storage would otherwise show as a broken connection.
        val room = target.absoluteFile.parentFile?.usableSpace ?: 0L
        if (room < apk.size) return@withContext failedDownload(ReleaseFailure.STORAGE)
        val result = try {
            val request = Request.Builder().url(apk.url).header("User-Agent", USER_AGENT).build()
            http.newCall(request).executeAsync().use { response ->
                if (response.isSuccessful) save(response, apk, partial) else failedDownload(ReleaseFailure.SERVER)
            }.also { if (it == DownloadResult.Downloaded) move(partial, target) }
        } catch (_: IOException) {
            failedDownload(ReleaseFailure.NETWORK)
        } catch (_: IllegalArgumentException) {
            failedDownload(ReleaseFailure.SERVER)
        }
        if (result != DownloadResult.Downloaded) partial.delete()
        result
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun apiRequest(url: HttpUrl): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", API_VERSION)
        .header("User-Agent", USER_AGENT)
        .build()

    private fun read(response: Response, channel: ReleaseChannel): LatestRelease = when {
        response.code == HTTP_NOT_FOUND -> LatestRelease.NoRelease

        response.isRateLimited() -> failed(ReleaseFailure.LIMITED)

        !response.isSuccessful -> failed(ReleaseFailure.SERVER)

        else -> try {
            val body = response.body.string()
            when (channel) {
                ReleaseChannel.STABLE ->
                    json.decodeFromString<GitHubRelease>(body).takeIf { it.isStable() }?.toLatest()

                // The newest release counts; while its APK is missing, for example still uploading, there is no
                // usable release, and the app keeps an update it has already downloaded.
                ReleaseChannel.DEV -> json.decodeFromString<List<GitHubRelease>>(body)
                    .filter { !it.draft && it.version != null }
                    .maxByOrNull { it.version!! }
                    ?.toLatest()
            } ?: LatestRelease.NoRelease
        } catch (_: SerializationException) {
            failed(ReleaseFailure.SERVER)
        } catch (_: IllegalArgumentException) {
            failed(ReleaseFailure.SERVER)
        }
    }

    private fun save(response: Response, apk: ReleaseApk, partial: File): DownloadResult {
        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        response.body.byteStream().use { input ->
            partial.outputStream().use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    written += count
                    if (written > apk.size) return DownloadResult.Mismatch
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }
        val matches = written == apk.size && digest.digest().toHex() == apk.sha256
        return if (matches) DownloadResult.Downloaded else DownloadResult.Mismatch
    }

    private fun Response.isRateLimited(): Boolean =
        code == HTTP_TOO_MANY_REQUESTS || (code == HTTP_FORBIDDEN && header("x-ratelimit-remaining") == "0")

    private fun failed(reason: ReleaseFailure): LatestRelease = LatestRelease.Failed(reason)

    private fun failedDownload(reason: ReleaseFailure): DownloadResult = DownloadResult.Failed(reason)

    private companion object {
        const val USER_AGENT = "Kombu"
        const val API_VERSION = "2022-11-28"
        const val RECENT_RELEASES = 30
        const val PARTIAL_SUFFIX = ".part"
        const val BUFFER_BYTES = 64 * 1024
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_TOO_MANY_REQUESTS = 429
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
) {
    val version: ReleaseVersion? get() = ReleaseVersion.parse(tag)

    fun isStable(): Boolean = !draft && !prerelease && version?.isStable == true

    fun toLatest(): LatestRelease.Available? = version?.let { version ->
        val name = "kombu-$version.apk"
        assets.firstOrNull { it.name == name }?.let { asset ->
            asset.sha256()?.let { LatestRelease.Available(version, ReleaseApk(name, asset.url, asset.size, it)) }
        }
    }

    private fun GitHubAsset.sha256(): String? = digest
        ?.takeIf { it.startsWith(DIGEST_PREFIX) }
        ?.removePrefix(DIGEST_PREFIX)
        ?.lowercase()
        ?.takeIf { SHA256_HEX.matches(it) }
}

@Serializable
internal data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long,
    val digest: String? = null,
)

private const val DIGEST_PREFIX = "sha256:"
private val SHA256_HEX = Regex("[0-9a-f]{64}")

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
