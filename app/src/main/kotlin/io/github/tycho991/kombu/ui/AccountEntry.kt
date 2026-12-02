package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tycho991.kombu.ui.account.AccountScreen
import io.github.tycho991.kombu.ui.account.AppUpdatesActions
import io.github.tycho991.kombu.ui.account.AppUpdatesViewModel

/** The account screen, with the section "App" when the app has an updater (design D6 of app-updates). */
@Composable
internal fun AccountEntry(
    current: MainUiState.SignedIn,
    main: MainViewModel,
    dependencies: KombuDependencies,
    back: () -> Unit,
) {
    val updates = dependencies.updates
    val viewModel: AppUpdatesViewModel? = updates?.let {
        viewModel(factory = viewModelFactory { initializer { AppUpdatesViewModel(it) } })
    }
    val state = viewModel?.state?.collectAsStateWithLifecycle()
    viewModel?.let {
        LifecycleResumeEffect(it) {
            it.refresh()
            onPauseOrDispose {}
        }
    }
    val context = LocalContext.current
    AccountScreen(
        server = current.server,
        loginName = current.loginName,
        onBack = back,
        onLogout = main::logout,
        unsyncedChanges = current.unsyncedChanges,
        updates = state?.value,
        updateActions = viewModel?.let {
            AppUpdatesActions(
                onChoose = it::choose,
                onAutomatic = it::setAutomatic,
                onCheck = it::checkNow,
                onInstall = it::installNow,
                onAllow = { context.startActivity(updates.installer.allowSetting()) },
            )
        } ?: AppUpdatesActions(),
    )
}
