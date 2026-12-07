package io.github.tycho991.kombu.bugreport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Task 1.2 of in-app-bug-reporter: the app state holds no free text from user data (design D6). */
class AppStateTest {
    @Test
    fun `every screen and area has its own stable English text`() {
        val screens = Screen.entries.map { it.key }
        assertEquals(screens.size, screens.toSet().size)
        assertTrue(screens.all { it.isNotBlank() && it.all { c -> c.code < 128 } }, "$screens")
        assertEquals("shopping list", Screen.SHOPPING_LIST.key)
        assertEquals("cooking mode", Screen.COOKING.key)
        assertEquals(Area.SHOPPING, Screen.SHOPPING_LIST.area)
        val areas = Area.entries.map { it.key }
        assertEquals(listOf("recipes", "shopping", "plan", "household", "account", "updates", "app"), areas)
        assertEquals(listOf(Area.RECIPES, Area.SHOPPING, Area.PLAN, Area.HOUSEHOLD), Area.entries.filter { it.syncs })
        listOf(Channel.entries.map { it.key }, BuildType.entries.map { it.key }, SyncOutcome.entries.map { it.key })
            .forEach { keys -> assertEquals(keys.size, keys.toSet().size) }
    }

    @Test
    fun `only strings from the system fit into the app state`() {
        val strings = fieldTypes(AppState::class.java).filterValues { it == String::class.java }.keys
        assertEquals(setOf("version", "androidRelease", "manufacturer", "model", "language"), strings)
        val allowed = setOf(
            String::class.java,
            Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            List::class.java,
            Screen::class.java,
            Channel::class.java,
            BuildType::class.java,
        )
        assertTrue(fieldTypes(AppState::class.java).values.all { it in allowed })
        // A sync row: an enum, numbers and nothing else.
        val sync = fieldTypes(AreaSync::class.java).values
        assertTrue(sync.none { it == String::class.java }, "$sync")
    }

    private fun fieldTypes(type: Class<*>): Map<String, Class<*>> = type.declaredFields.filterNot {
        java.lang.reflect.Modifier.isStatic(
            it.modifiers,
        )
    }.associate { it.name to it.type }
}
