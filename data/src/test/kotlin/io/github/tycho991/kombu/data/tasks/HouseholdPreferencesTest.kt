package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.data.account.TestDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Task 5.1 of room-tiles: the swipe hint is not seen at first, and its dismissal survives a restart. */
class HouseholdPreferencesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = folder.root.resolve("$HOUSEHOLD_DATASTORE_NAME.preferences_pb")

    @Test
    fun theHintIsNotSeenAtFirst() = runTest {
        val store = TestDataStore(file)

        assertFalse(HouseholdPreferences(store.dataStore).swipeHintSeen.first())
        store.close()
    }

    @Test
    fun aDismissedHintStaysDismissedForANewInstance() = runTest {
        val first = TestDataStore(file)
        HouseholdPreferences(first.dataStore).dismissSwipeHint()
        first.close()

        val second = TestDataStore(file)
        assertTrue(HouseholdPreferences(second.dataStore).swipeHintSeen.first())
        second.close()
    }
}
