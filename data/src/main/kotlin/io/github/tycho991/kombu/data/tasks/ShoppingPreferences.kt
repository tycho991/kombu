package io.github.tycho991.kombu.data.tasks

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Name of the DataStore file that holds the shopping preferences; the backup rules exclude it. */
const val SHOPPING_DATASTORE_NAME = "shopping"

/** The areas of the app the navigation bar switches between (design D1 of shopping-list). */
enum class Area {
    /** The recipes, the area of the first start. */
    RECIPES,

    /** The meal plan (design D9 of meal-plan). */
    PLAN,

    /** The shopping list. */
    SHOPPING,

    /** The household chores, last so that stored values stay valid (design D12 of household-chores). */
    HOUSEHOLD,
}

/** What Kombu remembers between starts for the navigation and the shopping list (design D1 of shopping-list). */
class ShoppingPreferences(private val dataStore: DataStore<Preferences>) {
    private val stored: Flow<Preferences> =
        dataStore.data.catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }

    /** The area used last; [Area.RECIPES] on the first start or when the file is unreadable. */
    val lastArea: Flow<Area> =
        stored
            .map { preferences -> Area.entries.firstOrNull { it.name == preferences[LAST_AREA] } ?: Area.RECIPES }
            .distinctUntilChanged()

    /** The list opened last, or `null` before any was opened. */
    val lastListId: Flow<Long?> = stored.map { it[LAST_LIST] }.distinctUntilChanged()

    /**
     * The catalog groups hidden from the category grid of the item details on this device (design D7 of
     * item-details-redesign); empty on the first start or when the file is unreadable. Stored names that are no
     * group are ignored.
     */
    val hiddenGroups: Flow<Set<CatalogGroup>> =
        stored
            .map { preferences ->
                preferences[HIDDEN_GROUPS].orEmpty()
                    .mapNotNull { name -> CatalogGroup.entries.firstOrNull { it.name == name } }
                    .toSet()
            }
            .distinctUntilChanged()

    /** Hides [group] from the category grid on this device when [hidden], and shows it again otherwise. */
    suspend fun setGroupHidden(group: CatalogGroup, hidden: Boolean) {
        dataStore.edit { preferences ->
            val names = preferences[HIDDEN_GROUPS].orEmpty()
            preferences[HIDDEN_GROUPS] = if (hidden) names + group.name else names - group.name
        }
    }

    /** Stores [area] as the area used last. */
    suspend fun setLastArea(area: Area) {
        dataStore.edit { it[LAST_AREA] = area.name }
    }

    /** Stores [listId] as the list opened last. */
    suspend fun setLastListId(listId: Long) {
        dataStore.edit { it[LAST_LIST] = listId }
    }

    private companion object {
        val LAST_AREA = stringPreferencesKey("last_area")
        val LAST_LIST = longPreferencesKey("last_list")
        val HIDDEN_GROUPS = stringSetPreferencesKey("hidden_groups")
    }
}
