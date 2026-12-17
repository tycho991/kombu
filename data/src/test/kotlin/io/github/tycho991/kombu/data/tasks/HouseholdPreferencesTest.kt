package io.github.tycho991.kombu.data.tasks

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.github.tycho991.kombu.data.account.TestDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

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

    /** Review findings: a failed write does not throw; the hint stays hidden until the next start. */
    @Test
    fun aFailedWriteHidesTheHintUntilTheNextStart() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data = flowOf(emptyPreferences())

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IOException("disk full")
        }
        val preferences = HouseholdPreferences(broken)

        assertFalse(preferences.swipeHintSeen.first())

        preferences.dismissSwipeHint()

        assertTrue(preferences.swipeHintSeen.first())
        assertFalse(HouseholdPreferences(broken).swipeHintSeen.first())
    }
}
