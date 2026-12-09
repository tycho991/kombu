package io.github.tycho991.kombu

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import androidx.core.splashscreen.R as SplashR

/**
 * Kombu's start screen (spec app-icon, "Start screen" and "Wordmark"). Robolectric runs on Android 12+, so the
 * animated theme is resolved there; the still theme of Android 10 and 11 is read from its resource file.
 */
@RunWith(RobolectricTestRunner::class)
class StartScreenThemeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun resourceOf(attr: Int): Int {
        val values = context.obtainStyledAttributes(R.style.Theme_Kombu_Starting, intArrayOf(attr))
        return try {
            values.getResourceId(0, 0)
        } finally {
            values.recycle()
        }
    }

    @Test
    fun mainActivityStartsWithTheStartScreen() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertEquals(R.style.Theme_Kombu_Starting, info.theme)
    }

    @Test
    fun onAndroid12TheStartScreenAnimatesTheIconAndShowsTheWordmark() {
        assertEquals(R.drawable.splash_icon_animated, resourceOf(SplashR.attr.windowSplashScreenAnimatedIcon))
        assertEquals(R.drawable.wordmark_start, resourceOf(android.R.attr.windowSplashScreenBrandingImage))
        assertEquals(R.color.ic_launcher_background, resourceOf(SplashR.attr.windowSplashScreenBackground))
        assertEquals(R.style.Theme_Kombu, resourceOf(SplashR.attr.postSplashScreenTheme))
    }

    @Test
    fun theThemeAndTheAnimatedIconLastAsLongAsTheStartScreenWaits() {
        val values = context.obtainStyledAttributes(
            R.style.Theme_Kombu_Starting,
            intArrayOf(SplashR.attr.windowSplashScreenAnimationDuration),
        )
        val themeDuration = try {
            values.getInt(0, 0).toLong()
        } finally {
            values.recycle()
        }
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/drawable/splash_icon_animated.xml"))
        val targets = document.getElementsByTagName("target")
        val iconDuration = (0 until targets.length).maxOf { index ->
            endOf(childElements(childElements(targets.item(index) as Element).single()).single())
        }

        assertEquals(START_ANIMATION_MILLIS, themeDuration)
        assertEquals(START_ANIMATION_MILLIS, iconDuration)
    }

    /** When an animator or a set of animators in an animated vector ends, in milliseconds after its start. */
    private fun endOf(animation: Element): Long {
        val own = animation.getAttribute("android:startOffset").toLongOrNull() ?: 0L
        return when (animation.tagName) {
            "set" -> {
                val ends = childElements(animation).map(::endOf)
                own + if (animation.getAttribute("android:ordering") == "sequentially") ends.sum() else ends.max()
            }

            else -> own + animation.getAttribute("android:duration").toLong()
        }
    }

    private fun childElements(element: Element): List<Element> =
        (0 until element.childNodes.length).map { element.childNodes.item(it) }.filterIsInstance<Element>()

    @Test
    fun onAndroid10And11TheStartScreenShowsTheStillIcon() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/themes.xml"))
        val styles = document.getElementsByTagName("style")
        val starting = (0 until styles.length).map { styles.item(it) as Element }
            .single { it.getAttribute("name") == "Theme.Kombu.Starting" }
        val items = starting.getElementsByTagName("item")
        val values = (0 until items.length).map { items.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.trim() }

        assertEquals("@drawable/ic_launcher_foreground", values["windowSplashScreenAnimatedIcon"])
        assertEquals("@color/ic_launcher_background", values["windowSplashScreenBackground"])
        assertEquals("@style/Theme.Kombu", values["postSplashScreenTheme"])
    }
}
