package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.sharing.ShareRoute
import io.github.tycho991.kombu.ui.sharing.ShareViewModel

/** The share screen on the signed-in back stack (design D3 of list-sharing). */
@Composable
internal fun ShareEntry(key: Route.Share, dependencies: KombuDependencies, back: () -> Unit) {
    val share = viewModel<ShareViewModel>(
        factory = viewModelFactory { initializer { ShareViewModel(key.href, key.kind, dependencies.sharing) } },
    )
    val unnamed = when (key.kind) {
        ShareKind.SHOPPING_LIST, ShareKind.CHORE_LIST -> R.string.lists_unnamed
        ShareKind.PLAN_CALENDAR -> R.string.plan_calendars_unnamed
    }
    ShareRoute(share, key.name ?: stringResource(unnamed), onBack = back)
}
