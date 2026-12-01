package io.github.tycho991.kombu.update

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.tycho991.kombu.releaseclient.DownloadResult
import io.github.tycho991.kombu.releaseclient.LatestRelease
import io.github.tycho991.kombu.releaseclient.ReleaseApk
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import java.io.File

/** [UpdatePreferences] in a file of [directory], written on [scope]. */
fun updatePreferences(directory: File, scope: CoroutineScope): UpdatePreferences = UpdatePreferences(
    PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "updates.preferences_pb") }),
)

/** The release `v<text>` with an APK named after it. */
fun available(text: String): LatestRelease.Available {
    val version = ReleaseVersion.parse(text)!!
    return LatestRelease.Available(version, ReleaseApk("kombu-$version.apk", "https://example.org/$version", 3, "00"))
}

/** [Releases] that answer what the test set, per channel, and record what was asked. */
class FakeReleases : Releases {
    val latest = mutableMapOf<ReleaseChannel, LatestRelease>()
    var download: DownloadResult = DownloadResult.Downloaded
    val asked = mutableListOf<ReleaseChannel>()
    val downloaded = mutableListOf<String>()

    override suspend fun latest(channel: ReleaseChannel): LatestRelease {
        asked += channel
        return latest[channel] ?: LatestRelease.NoRelease
    }

    override suspend fun download(apk: ReleaseApk, target: File): DownloadResult {
        downloaded += apk.name
        if (download == DownloadResult.Downloaded) target.writeText("apk")
        return download
    }
}

/** An [UpdateControl] that records the calls. */
class FakeUpdateControl : UpdateControl {
    val calls = mutableListOf<String>()
    override val manual = MutableStateFlow<ManualCheck>(ManualCheck.Idle)

    override fun startAutomatic() {
        calls += "startAutomatic"
    }

    override fun stopAutomatic() {
        calls += "stopAutomatic"
    }

    override fun checkNow() {
        calls += "checkNow"
    }

    override fun installLater(minutes: Long) {
        calls += "installLater($minutes)"
    }

    override fun cancelPendingInstall() {
        calls += "cancelPendingInstall"
    }

    override fun retryInstall(minutes: Long) {
        calls += "retryInstall($minutes)"
    }
}

/** An [AppUpdates] with [control] and [releases], storing its state in [preferences]. */
fun appUpdates(
    context: android.content.Context,
    preferences: UpdatePreferences,
    control: UpdateControl = FakeUpdateControl(),
    versionName: String = "0.2.0",
    enabled: Boolean = true,
    releases: Releases = FakeReleases(),
    directory: File = File(context.cacheDir, "updates"),
): AppUpdates {
    val notifications = UpdateNotifications(context)
    val code = ReleaseVersion.parse(versionName)?.code ?: 1
    // One lock for the ready update, as in the app.
    val lock = Mutex()
    val installer = UpdateInstaller(context, preferences, notifications, control, code, lock) { false }
    return AppUpdates(
        enabled = enabled,
        versionName = versionName,
        installedCode = code,
        preferences = preferences,
        control = control,
        installer = installer,
        check = UpdateCheck(releases, preferences, directory, code, lock, installer::withdraw),
        results = InstallResults(preferences, notifications, lock),
    )
}
