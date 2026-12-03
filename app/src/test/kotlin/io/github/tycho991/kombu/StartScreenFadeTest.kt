package io.github.tycho991.kombu

import android.content.Context
import android.os.Looper
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * The start screen's fade on a cold start (design D8 of app-icon). Android 12 and later draw the animated icon in a
 * [SurfaceView] inside the start screen, which takes only its own alpha; without its own fade the motif would stay
 * opaque over Kombu's first screen until the start screen is removed.
 */
@RunWith(RobolectricTestRunner::class)
class StartScreenFadeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theIconSurfaceFadesWithTheStartScreenBeforeItIsRemoved() {
        val surface = SurfaceView(context)
        val icon = FrameLayout(context).apply { addView(surface) }
        val screen = FrameLayout(context).apply { addView(icon) }
        var removed = false

        fadeOut(screen) { removed = true }
        assertFalse(removed)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FADE_MILLIS))

        assertEquals(0f, screen.alpha)
        assertEquals(0f, surface.alpha)
        assertTrue(removed)
    }

    private companion object {
        /** Longer than the fade of 200 ms. */
        const val FADE_MILLIS = 500L
    }
}
