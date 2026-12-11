package io.github.tycho991.kombu.ui.navigation

import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Task 1.2 of outside-link-guards: editor, recipe view and cooking keys saved by a version without their attempt still
 * restore (design D1 to D3). The back stack is saved in the same saved-state format.
 */
@RunWith(RobolectricTestRunner::class)
class RouteSavingTest {
    /** The editor key as versions before outside-link-guards saved it. */
    @Serializable
    @SerialName(EDITOR_NAME)
    private data class EditorBeforeAttempt(
        val localId: Long? = null,
        val sharedText: String? = null,
        val linkDraft: String? = null,
    )

    /** The recipe view key as versions before outside-link-guards saved it. */
    @Serializable
    @SerialName(VIEW_NAME)
    private data class ViewBeforeAttempt(val localId: Long, val servings: Int? = null)

    /** The cooking key as versions before outside-link-guards saved it. */
    @Serializable
    @SerialName(COOKING_NAME)
    private data class CookingBeforeAttempt(val localId: Long, val servings: Int? = null, val step: Int? = null)

    @Test
    fun aRecipeViewAndCookingSavedWithoutAttemptRestoreWithTheEmptyOne() {
        assertEquals(VIEW_NAME, Route.RecipeDetail.serializer().descriptor.serialName)
        assertEquals(COOKING_NAME, Route.Cooking.serializer().descriptor.serialName)
        val view = encodeToSavedState(ViewBeforeAttempt.serializer(), ViewBeforeAttempt(3, servings = 4))
        val cooking = encodeToSavedState(CookingBeforeAttempt.serializer(), CookingBeforeAttempt(3, step = 2))

        assertEquals(Route.RecipeDetail(3, servings = 4), decodeFromSavedState(Route.RecipeDetail.serializer(), view))
        assertEquals(Route.Cooking(3, step = 2), decodeFromSavedState(Route.Cooking.serializer(), cooking))
    }

    @Test
    fun anEditorSavedWithoutAttemptRestoresWithTheEmptyOne() {
        assertEquals(EDITOR_NAME, Route.RecipeEditor.serializer().descriptor.serialName)
        val saved = encodeToSavedState(EditorBeforeAttempt.serializer(), EditorBeforeAttempt(sharedText = "Suppe"))

        val restored = decodeFromSavedState(Route.RecipeEditor.serializer(), saved)

        assertEquals(Route.RecipeEditor(sharedText = "Suppe"), restored)
        assertEquals("", restored.attempt)
    }

    /** The settings key as versions before no-equal-keys saved it: a data object without fields. */
    @Serializable
    @SerialName(ACCOUNT_NAME)
    private data object AccountBeforeAttempt

    @Test
    fun aScreenSavedAsDataObjectRestoresWithTheEmptyAttempt() {
        assertEquals(ACCOUNT_NAME, Route.Account.serializer().descriptor.serialName)
        val saved = encodeToSavedState(AccountBeforeAttempt.serializer(), AccountBeforeAttempt)

        assertEquals(Route.Account(), decodeFromSavedState(Route.Account.serializer(), saved))
    }

    /** The household area as versions before tag-scan-keeps-screens saved it: a data object without fields. */
    @Serializable
    @SerialName(HOUSEHOLD_NAME)
    private data object HouseholdBeforeAttempt

    @Test
    fun aHouseholdAreaSavedAsDataObjectRestoresWithTheEmptyAttempt() {
        assertEquals(HOUSEHOLD_NAME, Route.Household.serializer().descriptor.serialName)
        val saved = encodeToSavedState(HouseholdBeforeAttempt.serializer(), HouseholdBeforeAttempt)

        assertEquals(Route.Household(), decodeFromSavedState(Route.Household.serializer(), saved))
    }

    @Test
    fun anEditorWithAttemptRestoresIt() {
        val key = Route.RecipeEditor(linkDraft = "{}", attempt = "a1")

        val restored = decodeFromSavedState(
            Route.RecipeEditor.serializer(),
            encodeToSavedState(Route.RecipeEditor.serializer(), key),
        )

        assertEquals(key, restored)
    }

    private companion object {
        const val EDITOR_NAME = "io.github.tycho991.kombu.ui.navigation.Route.RecipeEditor"
        const val VIEW_NAME = "io.github.tycho991.kombu.ui.navigation.Route.RecipeDetail"
        const val COOKING_NAME = "io.github.tycho991.kombu.ui.navigation.Route.Cooking"
        const val ACCOUNT_NAME = "io.github.tycho991.kombu.ui.navigation.Route.Account"
        const val HOUSEHOLD_NAME = "io.github.tycho991.kombu.ui.navigation.Route.Household"
    }
}
