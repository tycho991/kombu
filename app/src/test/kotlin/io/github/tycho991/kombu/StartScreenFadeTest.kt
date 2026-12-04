package io.github.tycho991.kombu

import android.content.Context
import android.os.Looper
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun theIconSurfaceIsFadedOutWhenTheStartScreenIsRemoved() {
        val surface = SurfaceView(context)
        val icon = FrameLayout(context).apply { addView(surface) }
        val screen = FrameLayout(context).apply { addView(icon) }
        var surfaceAlphaAtRemoval: Float? = null

        fadeOut(screen) { surfaceAlphaAtRemoval = surface.alpha }
        assertNull(surfaceAlphaAtRemoval)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FADE_OUT_MILLIS + FRAME_MILLIS))

        assertEquals(0f, screen.alpha)
        assertEquals(0f, surfaceAlphaAtRemoval)
    }

    private companion object {
        /** One frame after the fade's end, for the end action to run. */
        const val FRAME_MILLIS = 20L
    }
}
