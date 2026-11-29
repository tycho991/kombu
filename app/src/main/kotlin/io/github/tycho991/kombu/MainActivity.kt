package io.github.tycho991.kombu

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.KombuDependencies
import io.github.tycho991.kombu.ui.navigation.CookingLink
import io.github.tycho991.kombu.ui.navigation.cookingLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** The single activity of the app; it hosts the Compose UI and passes on links from timer notifications. */
class MainActivity : ComponentActivity() {
    private val link = MutableStateFlow<CookingLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity has already handled its intent; its back stack is restored instead.
        if (savedInstanceState == null) link.value = intent.cookingLink()
        val container = (application as KombuApplication).container
        val dependencies = KombuDependencies(
            container.accounts,
            container.recipes,
            container.browse,
            container.sync,
            container.timers,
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
        intent.cookingLink()?.let { link.value = it }
    }
}
