package io.github.tycho991.kombu.ui.account

import io.github.tycho991.kombu.releaseclient.ReleaseChannel

/** What the section "App" can do. */
data class AppUpdatesActions(
    val onChoose: (ReleaseChannel) -> Unit = {},
    val onAutomatic: (Boolean) -> Unit = {},
    val onCheck: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onAllow: () -> Unit = {},
)
