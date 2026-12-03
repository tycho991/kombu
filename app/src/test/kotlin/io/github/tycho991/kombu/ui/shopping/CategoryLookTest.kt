package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Tasks 2.1 and 2.2 of shopping-list-layout: symbol and color from the category alone (design D2 and D3). */
class CategoryLookTest {
    private val order = GroupOrder.default

    private fun look(category: String?, order: GroupOrder? = this.order) = categoryLook(category, order, Locale.GERMAN)

    @Test
    fun aCatalogGroupShowsItsSymbolInEitherLanguage() {
        assertEquals(CategoryLook.Group(CatalogGroup.COLD_SHELF), look("Kühlregal"))
        assertEquals(CategoryLook.Group(CatalogGroup.COLD_SHELF), look("Cold shelf"))
        assertEquals(CategoryLook.Group(CatalogGroup.FROZEN), look(" tiefkühl "))
    }

    @Test
    fun aCategoryOfTheHouseholdShowsTheSameLetterAndColorInAnyCase() {
        val upper = look("Kasse")
        val lower = look("kasse")

        assertEquals(upper, lower)
        assertEquals("K", (upper as CategoryLook.Letter).letter)
    }

    @Test
    fun noCategoryOrABlankOneShowsTheNeutralSymbol() {
        assertEquals(CategoryLook.None, look(null))
        assertEquals(CategoryLook.None, look(""))
        assertEquals(CategoryLook.None, look("   "))
    }

    @Test
    fun aCategoryStartingWithoutALetterShowsItsFirstCharacter() {
        assertEquals("1", (look("1-Euro-Laden") as CategoryLook.Letter).letter)
        assertEquals("Ö", (look("öko") as CategoryLook.Letter).letter)
        assertEquals("🥕", (look("🥕 Karotten") as CategoryLook.Letter).letter)
    }

    @Test
    fun aNegativeHashStillGivesAColorOfThePalette() {
        // "polygenelubricants" hashes to Int.MIN_VALUE.
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        val index = (look("polygenelubricants") as CategoryLook.Letter).colorIndex

        assertTrue(index in CategoryColors.letterPalette.indices)
        assertEquals(Math.floorMod(Int.MIN_VALUE, CategoryColors.letterPalette.size), index)
    }

    @Test
    fun whileTheCatalogsLoadEveryCategoryIsALetter() {
        assertEquals("K", (look("Kühlregal", order = null) as CategoryLook.Letter).letter)
    }

    @Test
    fun everyGroupHasASymbolAndAColorOnWhichWhiteReads() {
        assertEquals(CatalogGroup.entries.toSet(), CategoryColors.groups.keys)
        CategoryColors.groups.forEach { (group, look) ->
            val contrast = contrast(Color.White, look.second)
            assertTrue("$group has a contrast of $contrast", contrast >= MIN_CONTRAST)
        }
        val neutral = contrast(CategoryColors.noneContent, CategoryColors.noneBackground)
        assertTrue("the neutral symbol has a contrast of $neutral", neutral >= MIN_CONTRAST)
    }

    /** The WCAG contrast ratio of two colors. */
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private companion object {
        /** WCAG 1.4.11, non-text contrast of graphical objects. */
        const val MIN_CONTRAST = 3f
    }
}
