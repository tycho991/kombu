package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 3.5 of shopping-list and 2.3 of atomic-item-edits: the shopping screens speak German (spec localization). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class ShoppingGermanTest : ShoppingTestBase() {
    @Test
    fun theShoppingListIsInGerman() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Brot", "Bäcker")
            item(list, "Batterien")
            item(list, "Milch") { copy(base = ics("milch", "Milch", done = true)) }
            item(list, "Käse") {
                copy(
                    local = ics("kaese", "Bergkäse"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = base,
                )
            }
        }

        waitFor("Einkauf")
        waitForCategory("Batterien", "Ohne Kategorie")
        waitFor("Erledigt (1)")
        waitFor("Eintrag hinzufügen")
        waitUntilRead("the light in German", {
            count(hasContentDescription("Abgleich: 1 zu klären. Details zeigen."))
        }) { it == 1 }
        waitFor("Auf zwei Geräten geändert – zum Entscheiden antippen")
        composeRule.onNodeWithText("Bergkäse").performClick()
        waitFor("Meine behalten")
        waitFor("Die vom Server übernehmen")
    }

    @Test
    fun aRefusedSaveIsPointedOutInGerman() {
        lateinit var list: LocalTaskList
        lateinit var milch: LocalTask
        start {
            list = chosen("einkauf", "Einkauf")
            milch = item(list, "Milch")
        }

        renameAfterAConflict(milch, "Milch", opened = "Menge")

        waitFor("Milch nicht gespeichert: Es gibt einen Konflikt zu lösen.")
        assertKeptAfterTheRefusal(list, "Milch")
    }

    @Test
    fun manageListsIsInGerman() {
        start {
            lists.add("einkauf_shared_by_bob", "Einkauf", writable = false, owned = false, ownerName = "Bob")
        }

        waitFor("Noch keine Liste gewählt", substring = true)
        composeRule.onNodeWithText("Listen verwalten").performClick()

        waitFor("Nur lesen")
        composeRule.onNodeWithContentDescription("Geteilt von Bob", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Neue Liste", useUnmergedTree = true).assertExists()
        composeRule.onNode(hasContentDescription("Zurück")).performClick()
        waitFor("Noch keine Liste gewählt", substring = true)
    }
}
