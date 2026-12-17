package io.github.tycho991.kombu

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.tags.NfcTagWriter
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.KombuDependencies
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.appLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** The single activity of the app; it hosts the Compose UI and passes on timer links and shared recipe text. */
class MainActivity : ComponentActivity() {
    private val link = MutableStateFlow<AppLink?>(null)

    /** Whether this activity was a cold start of Kombu, on which the start screen plays to its end (design D8). */
    internal var coldStart = false
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        // On a cold start the start screen plays to its end (design D8).
        coldStart = (application as KombuApplication).starts.coldStart()
        val startScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        startScreen.setOnExitAnimationListener { provider -> exitStartScreen(provider, coldStart) }
        enableEdgeToEdge()
        // A recreated activity has already handled its intent; its back stack is restored instead.
        if (savedInstanceState == null) link.value = intent.appLink()
        val container = (application as KombuApplication).container
        val dependencies = KombuDependencies(
            container.accounts,
            container.recipes,
            container.browse,
            container.sync,
            container.timers,
            container.tasks,
            container.taskLists,
            container.shopping,
            container.meals,
            container.planCalendars,
            chores = container.chores,
            choreLists = container.choreLists,
            sharing = container.sharing,
            catalogs = container.catalogs,
            links = container.links,
            updates = container.updates,
            withoutSync = { block -> container.syncRunner.withoutSync(block) },
            errorLog = container.errorLog,
            reporting = container.reporting,
            householdRequests = container.householdRequests,
            tagWriter = NfcTagWriter(this),
            household = container.household,
            stores = container.stores,
        )
        setContent {
            val current by link.collectAsStateWithLifecycle()
            KombuTheme {
                KombuApp(dependencies, link = current, onLinkHandled = { link.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.appLink()?.let { link.value = it }
    }
}
