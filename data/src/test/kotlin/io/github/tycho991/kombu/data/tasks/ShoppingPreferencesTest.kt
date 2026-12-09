package io.github.tycho991.kombu.data.tasks

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.tycho991.kombu.data.account.TestDataStore
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Task 1.2 of shopping-list: the area and the list used last survive a restart. */
class ShoppingPreferencesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = folder.root.resolve("$SHOPPING_DATASTORE_NAME.preferences_pb")

    @Test
    fun defaultsToTheRecipesAndNoList() = runTest {
        val store = TestDataStore(file)
        val preferences = ShoppingPreferences(store.dataStore)

        assertEquals(Area.RECIPES, preferences.lastArea.first())
        assertNull(preferences.lastListId.first())
        store.close()
    }

    @Test
    fun theAreaAndTheListSurviveANewInstance() = runTest {
        val first = TestDataStore(file)
        ShoppingPreferences(first.dataStore).apply {
            setLastArea(Area.SHOPPING)
            setLastListId(7)
        }
        first.close()

        val second = TestDataStore(file)
        val preferences = ShoppingPreferences(second.dataStore)
        assertEquals(Area.SHOPPING, preferences.lastArea.first())
        assertEquals(7L, preferences.lastListId.first())
        second.close()
    }

    @Test
    fun anUnknownAreaAndAnUnreadableFileReadAsRecipes() = runTest {
        val store = TestDataStore(file)
        store.dataStore.edit { it[stringPreferencesKey("last_area")] = "MEAL_PLAN" }
        assertEquals(Area.RECIPES, ShoppingPreferences(store.dataStore).lastArea.first())
        store.close()

        file.writeText("no preferences")
        val broken = TestDataStore(file)
        assertEquals(Area.RECIPES, ShoppingPreferences(broken.dataStore).lastArea.first())
        assertNull(ShoppingPreferences(broken.dataStore).lastListId.first())
        broken.close()
    }

    // Task 2.2 of item-details-redesign

    @Test
    fun hiddenGroupsSurviveANewInstanceAndCanBeShownAgain() = runTest {
        val first = TestDataStore(file)
        ShoppingPreferences(first.dataStore).apply {
            assertEquals(emptySet<CatalogGroup>(), hiddenGroups.first())
            setGroupHidden(CatalogGroup.MEAT_FISH, hidden = true)
            setGroupHidden(CatalogGroup.FROZEN, hidden = true)
            setGroupHidden(CatalogGroup.FROZEN, hidden = false)
        }
        first.close()

        val second = TestDataStore(file)
        assertEquals(setOf(CatalogGroup.MEAT_FISH), ShoppingPreferences(second.dataStore).hiddenGroups.first())
        second.close()
    }

    @Test
    fun unknownGroupNamesAndAnUnreadableFileHideNothing() = runTest {
        val store = TestDataStore(file)
        store.dataStore.edit { it[stringSetPreferencesKey("hidden_groups")] = setOf("PETS", "DRINKS") }
        assertEquals(setOf(CatalogGroup.DRINKS), ShoppingPreferences(store.dataStore).hiddenGroups.first())
        store.close()

        file.writeText("no preferences")
        val broken = TestDataStore(file)
        assertEquals(emptySet<CatalogGroup>(), ShoppingPreferences(broken.dataStore).hiddenGroups.first())
        broken.close()
    }
}
