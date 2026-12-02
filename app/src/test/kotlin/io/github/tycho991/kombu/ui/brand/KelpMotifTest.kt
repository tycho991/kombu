package io.github.tycho991.kombu.ui.brand

import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The moving motif (spec app-icon, "Motif in motion" and "Reduced motion"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class KelpMotifTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun animatorScale(scale: Float) {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun frames(): MutableList<Long> {
        val frames = mutableListOf<Long>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { KombuTheme { KelpMotif(96.dp, frameObserver = { frames += it }) } }
        composeRule.mainClock.advanceTimeBy(ONE_SECOND)
        return frames
    }

    @Test
    fun theMotifMovesWhileItIsShown() {
        animatorScale(1f)

        val frames = frames()

        assertTrue(frames.isNotEmpty())
        assertTrue(frames.last() > 0)
    }

    @Test
    fun withAnimationsRemovedTheMotifStandsStill() {
        animatorScale(0f)

        assertEquals(emptyList<Long>(), frames())
    }

    @Test
    fun screenReadersSkipTheMotif() {
        composeRule.setContent { KombuTheme { KelpMotif(96.dp) } }

        val node = composeRule.onNodeWithTag(KELP_MOTIF_TAG, useUnmergedTree = true).fetchSemanticsNode()

        assertFalse(SemanticsProperties.ContentDescription in node.config)
        assertFalse(SemanticsProperties.Text in node.config)
        assertTrue(node.children.isEmpty())
    }

    private companion object {
        const val ONE_SECOND = 1_000L
    }
}
