package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.recipes.db.toEntity
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.recipes.synced
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Tasks 2.3 and 2.4 of meal-plan: the week, offline edits of meals, refusals and conflict resolution. */
@RunWith(RobolectricTestRunner::class)
class MealRepositoryTest {
    private val database = inMemoryDatabase()
    private var uids = 0
    private val repository = MealRepository(
        database = database,
        servingsWording = ::wording,
        server = { server },
        clock = mealClock,
        zone = { berlin },
        newUid = { "uid-${++uids}" },
    )
    private val calendars = database.planCalendarDao()
    private val meals = database.mealDao()

    @After
    fun close() {
        database.close()
    }

    private suspend fun calendar(edit: PlanCalendar.() -> PlanCalendar = { this }): Long =
        calendars.insert(planCalendar().edit().toEntity())

    private suspend fun insert(meal: LocalMeal): Long = meals.insert(meal.toEntity(berlin))

    private suspend fun week(): List<PlannedMeal> = repository.week(monday).first()

    private suspend fun shown(localId: Long): VEvent =
        checkNotNull(VEvent.parse(checkNotNull(repository.meal(localId)?.shown)))

    private fun friday(): LocalDate = monday.plusDays(4)

    // Week

    @Test
    fun mealsArePlacedOnTheirDayInTheNearestSlot() = runTest {
        val id = calendar()
        insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))
        insert(syncedMeal(id, "b", "Brot", "2026-12-04T18:45"))
        insert(syncedMeal(id, "c", "Brunch", "2026-12-05T10:30"))
        insert(syncedMeal(id, "x", "Nächste Woche", "2026-12-07T08:00"))

        val week = week()

        assertEquals(listOf("Linsensuppe", "Brot", "Brunch"), week.map { it.title })
        assertEquals(listOf(MealSlot.DINNER, MealSlot.DINNER, MealSlot.LUNCH), week.map { it.slot })
        assertEquals(listOf(friday(), friday(), monday.plusDays(5)), week.map { it.date })
        assertEquals(at("2026-12-05T10:30").toInstant(), week.last().start)
    }

    @Test
    fun allDayEventsAreShownOnEachDayAboveTheSlots() = runTest {
        val id = calendar()
        val ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:g\r\nDTSTART;VALUE=DATE:20261205\r\n" +
            "DTEND;VALUE=DATE:20261208\r\nSUMMARY:Grillfest\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        insert(syncedMeal(id, "g", "x", "2026-12-05T12:00").copy(base = ics))

        val week = week()

        assertEquals(listOf(monday.plusDays(5), monday.plusDays(6)), week.map { it.date })
        assertTrue(week.all { it.allDay && it.slot == null && it.title == "Grillfest" })
    }

    @Test
    fun recurringEventsAreShownOncePerOccurrence() = runTest {
        val id = calendar()
        val weekly = mealIcs("p", "Pizza", "2026-11-06T19:00").replace("END:VEVENT", "RRULE:FREQ=WEEKLY\r\nEND:VEVENT")
        insert(syncedMeal(id, "p", "x", "2026-11-06T19:00").copy(base = weekly))

        val week = week()
        val next = repository.week(monday.plusWeeks(1)).first()

        assertEquals(listOf(friday()), week.map { it.date })
        assertTrue(week.single().recurring)
        assertEquals(MealSlot.DINNER, week.single().slot)
        assertEquals(listOf(friday().plusWeeks(1)), next.map { it.date })
    }

    @Test
    fun slotsFollowTheCalendarsTimes() = runTest {
        val id = calendar {
            copy(
                slots = SlotTimes(
                    java.time.LocalTime.of(7, 0),
                    java.time.LocalTime.of(11, 0),
                    java.time.LocalTime.of(17, 0),
                ),
            )
        }
        insert(syncedMeal(id, "c", "Brunch", "2026-12-05T10:30"))
        insert(syncedMeal(id, "d", "Abend", "2026-12-05T14:30"))

        assertEquals(listOf(MealSlot.LUNCH, MealSlot.DINNER), week().map { it.slot })
    }

    @Test
    fun theRecipeIsTakenFromTheLinkOnTheSignedInServer() = runTest {
        val id = calendar()
        val link = mealIcs("a", "Linsensuppe", "2026-12-04T18:30") { setRecipe("12", server) }
            .replace("X-KOMBU-RECIPE:12\r\n", "")
        insert(syncedMeal(id, "a", "x", "2026-12-04T18:30").copy(base = link))

        assertEquals("12", week().single().recipeId)
    }

    // Adding

    @Test
    fun planningARecipeStoresItAtTheSlotsTimeWithServings() = runTest {
        calendar()

        val result = repository.add(friday(), MealSlot.DINNER, "Linsensuppe", PlannedRecipe(3, "12"), servings = 6)

        val localId = (result as MealResult.Done).localId
        val event = shown(localId)
        assertEquals("Linsensuppe", event.summary)
        assertEquals(at("2026-12-04T18:30").toInstant(), event.times(berlin)?.start)
        assertEquals(at("2026-12-04T19:00").toInstant(), event.times(berlin)?.end)
        assertEquals("12", event.recipe(server))
        assertEquals(6, event.servings)
        assertEquals("6 servings", event.description)
        assertEquals(TaskState.CREATED, repository.meal(localId)?.state)
        assertEquals("${PLAN_HREF}uid-1.ics", repository.meal(localId)?.href)
        assertEquals(1L, database.mealSyncStatusDao().get()?.localChangeSeq)
        val planned = week().single()
        assertEquals(6, planned.servings)
        assertTrue(planned.pending)
    }

    @Test
    fun aFreeTextMealHasNoRecipe() = runTest {
        calendar()

        val localId = (repository.add(monday.plusDays(5), MealSlot.LUNCH, "Reste") as MealResult.Done).localId

        assertNull(shown(localId).recipe(server))
        assertNull(shown(localId).servings)
        assertEquals(MealSlot.LUNCH, week().single().slot)
    }

    @Test
    fun aRecipeWithoutCookbookIdIsPlannedAsWaiting() = runTest {
        calendar()

        val localId = (repository.add(friday(), MealSlot.DINNER, "Neu", PlannedRecipe(9, null)) as MealResult.Done)
            .localId

        assertEquals(9L, repository.meal(localId)?.pendingRecipeLocalId)
        assertNull(shown(localId).recipe(server))
        assertEquals(9L, week().single().pendingRecipeLocalId)
    }

    @Test
    fun addingNeedsAWritableCalendar() = runTest {
        assertEquals(MealResult.NoCalendar, repository.add(friday(), MealSlot.DINNER, "Reste"))
        val id = calendar { copy(writable = false) }
        assertEquals(MealResult.ReadOnly, repository.add(friday(), MealSlot.DINNER, "Reste"))
        calendars.update(checkNotNull(calendars.get()).copy(writable = true, state = PlanState.GONE))
        assertEquals(MealResult.CalendarGone, repository.add(friday(), MealSlot.DINNER, "Reste"))
        assertTrue(meals.forCalendar(id).isEmpty())
    }

    // Changing

    @Test
    fun movingAMealGivesItTheNewSlotsTime() = runTest {
        val id = calendar()
        val localId = insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))

        val result = repository.change(localId, MealEdit.Move(monday.plusDays(3), MealSlot.LUNCH))

        assertEquals(MealResult.Done(localId), result)
        assertEquals(at("2026-12-03T12:30").toInstant(), shown(localId).times(berlin)?.start)
        assertEquals(at("2026-12-03T13:00").toInstant(), shown(localId).times(berlin)?.end)
        assertEquals(TaskState.CHANGED, repository.meal(localId)?.state)
    }

    @Test
    fun anEventFromAnotherAppKeepsItsLengthAndAnAllDayEventGetsAMealsLength() = runTest {
        val id = calendar()
        val brunch = VEvent.create("b", "Brunch", at("2026-12-05T10:30"), at("2026-12-05T12:00")).toIcs()
        val longId = insert(syncedMeal(id, "b", "x", "2026-12-05T10:30").copy(base = brunch))
        val day = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:g\r\nDTSTART;VALUE=DATE:20261205\r\n" +
            "SUMMARY:Grillfest\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val dayId = insert(syncedMeal(id, "g", "x", "2026-12-05T12:00").copy(base = day))

        repository.change(longId, MealEdit.Move(monday.plusDays(6), MealSlot.DINNER))
        repository.change(dayId, MealEdit.Move(monday.plusDays(6), MealSlot.LUNCH))

        assertEquals(at("2026-12-06T20:00").toInstant(), shown(longId).times(berlin)?.end)
        assertEquals(at("2026-12-06T13:00").toInstant(), shown(dayId).times(berlin)?.end)
        assertFalse(shown(dayId).times(berlin)!!.allDay)
    }

    @Test
    fun changingServingsAndTitle() = runTest {
        val id = calendar()
        val localId = insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))

        repository.change(localId, MealEdit.SetServings(2), MealEdit.Rename("Rote Linsensuppe"))
        assertEquals(2, shown(localId).servings)
        assertEquals("Rote Linsensuppe", week().single().title)
        repository.change(localId, MealEdit.SetServings(null))

        assertNull(shown(localId).servings)
        assertNull(shown(localId).description)
    }

    @Test
    fun aMoveAndServingsInOneEditAreOnePendingChange() = runTest {
        val id = calendar()
        val localId = insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))

        repository.change(localId, MealEdit.Move(monday.plusDays(5), MealSlot.DINNER), MealEdit.SetServings(3))

        assertEquals(1L, database.mealSyncStatusDao().get()?.localChangeSeq)
        assertEquals(3, shown(localId).servings)
        assertEquals(at("2026-12-05T18:30").toInstant(), shown(localId).times(berlin)?.start)
        assertEquals(MealResult.Done(localId), repository.change(localId))
    }

    @Test
    fun aMealCreatedHereStaysCreatedWhenChanged() = runTest {
        calendar()
        val localId = (repository.add(friday(), MealSlot.DINNER, "Reste") as MealResult.Done).localId

        repository.change(localId, MealEdit.Rename("Reste vom Vortag"))

        assertEquals(TaskState.CREATED, repository.meal(localId)?.state)
    }

    @Test
    fun editsAreRefusedForConflictsRecurringAndMissingMeals() = runTest {
        val id = calendar()
        val conflict = insert(
            syncedMeal(
                id,
                "k",
                "Dal",
                "2026-12-04T18:30",
            ).copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED),
        )
        val weekly = mealIcs("p", "Pizza", "2026-11-06T19:00").replace("END:VEVENT", "RRULE:FREQ=WEEKLY\r\nEND:VEVENT")
        val recurring = insert(syncedMeal(id, "p", "x", "2026-11-06T19:00").copy(base = weekly))
        val deleted = insert(syncedMeal(id, "d", "Alt", "2026-12-04T12:30").copy(state = TaskState.DELETED))

        assertEquals(MealResult.InConflict, repository.change(conflict, MealEdit.SetServings(2)))
        assertEquals(MealResult.Recurring, repository.change(recurring, MealEdit.Rename("x")))
        assertEquals(MealResult.Recurring, repository.remove(recurring))
        assertEquals(MealResult.NotFound, repository.change(deleted, MealEdit.Rename("x")))
        assertEquals(MealResult.NotFound, repository.change(999, MealEdit.Rename("x")))
        assertEquals(MealResult.NotFound, repository.remove(999))
        assertEquals(null, database.mealSyncStatusDao().get())
    }

    @Test
    fun aMealGoneWhileItsDetailsAreOpenIsNotSaved() = runTest {
        val id = calendar()
        val localId = insert(syncedMeal(id, "r", "Reste", "2026-12-05T12:30"))
        val details = repository.planned(localId).first()
        meals.delete(localId)

        assertEquals("Reste", details?.title)
        assertEquals(MealResult.NotFound, repository.change(localId, MealEdit.SetServings(2)))
        assertNull(repository.planned(localId).first())
    }

    @Test
    fun editsAreRefusedInReadOnlyAndGoneCalendars() = runTest {
        val id = calendar { copy(writable = false) }
        val localId = insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))

        assertEquals(MealResult.ReadOnly, repository.change(localId, MealEdit.SetServings(2)))
        calendars.update(checkNotNull(calendars.get()).copy(writable = true, state = PlanState.GONE))
        assertEquals(MealResult.CalendarGone, repository.remove(localId))
    }

    // Removing

    @Test
    fun aMealAddedAndRemovedOfflineLeavesNothingToUpload() = runTest {
        calendar()
        val localId = (repository.add(monday.plusDays(5), MealSlot.LUNCH, "Reste") as MealResult.Done).localId

        repository.remove(localId)

        assertNull(repository.meal(localId))
        assertTrue(meals.pending().isEmpty())
    }

    @Test
    fun aSyncedMealIsDeletedOnTheNextSync() = runTest {
        val id = calendar()
        val localId = insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-04T18:30"))

        repository.remove(localId)

        assertEquals(TaskState.DELETED, repository.meal(localId)?.state)
        assertNull(repository.meal(localId)?.local)
        assertTrue(week().isEmpty())
        assertEquals(1, repository.unsyncedCount())
    }

    // Recipes

    @Test
    fun theRecipeOfAMealIsFoundOnTheDevice() = runTest {
        val id = calendar()
        val recipeId = database.recipeDao().insert(synced("Linsensuppe", "12").toEntity())
        val deletedId = database.recipeDao().insert(synced("Alt", "13").copy(state = RecipeState.DELETED).toEntity())
        insert(
            syncedMeal(
                id,
                "a",
                "Linsensuppe",
                "2026-12-04T18:30",
            ).copy(base = mealIcs("a", "Linsensuppe", "2026-12-04T18:30") { setRecipe("12", server) }),
        )
        val planned = week().single()

        assertEquals(recipeId, repository.recipeOf(planned))
        assertNull(repository.recipeOf(planned.copy(recipeId = "13")))
        assertNull(repository.recipeOf(planned.copy(recipeId = "99")))
        assertEquals(recipeId, repository.recipeOf(planned.copy(recipeId = null, pendingRecipeLocalId = recipeId)))
        assertNull(repository.recipeOf(planned.copy(recipeId = null, pendingRecipeLocalId = deletedId)))
        assertNull(repository.recipeOf(planned.copy(recipeId = null)))
    }

    @Test
    fun theStartsOfTheMealsPerRecipe() = runTest {
        val id = calendar()
        val soup = database.recipeDao().insert(synced("Linsensuppe", "12").toEntity())
        val pending = database.recipeDao().insert(synced("Pfannkuchen", "14").copy(remoteId = null).toEntity())
        database.recipeDao().insert(synced("Alt", "13").copy(state = RecipeState.DELETED).toEntity())
        fun withRecipe(uid: String, start: String, recipeId: String) =
            syncedMeal(id, uid, "x", start).copy(base = mealIcs(uid, "x", start) { setRecipe(recipeId, server) })
        insert(withRecipe("a", "2026-12-04T18:30", "12"))
        insert(withRecipe("b", "2026-12-06T18:30", "12"))
        insert(withRecipe("c", "2026-12-05T18:30", "13"))
        insert(withRecipe("d", "2026-12-05T12:00", "12").copy(state = TaskState.DELETED))
        insert(syncedMeal(id, "e", "Pfannkuchen", "2026-12-05T08:00").copy(pendingRecipeLocalId = pending))
        insert(syncedMeal(id, "f", "Ohne Rezept", "2026-12-05T19:00"))

        val times = repository.recipeTimes().first()

        fun millis(text: String) = at(text).toInstant().toEpochMilli()
        assertEquals(
            mapOf(
                soup to listOf(millis("2026-12-04T18:30"), millis("2026-12-06T18:30")),
                pending to listOf(millis("2026-12-05T08:00")),
            ),
            times.mapValues { it.value.sorted() },
        )
    }

    @Test
    fun theMealsOfAPeriodAreListedOnce() = runTest {
        val id = calendar()
        insert(syncedMeal(id, "a", "Linsensuppe", "2026-12-03T18:30"))
        insert(syncedMeal(id, "b", "Pfannkuchen", "2026-12-05T08:00"))
        insert(syncedMeal(id, "c", "Später", "2026-12-08T08:00"))

        val meals = repository.mealsFrom(monday.plusDays(2), monday.plusDays(6))

        assertEquals(listOf("Linsensuppe", "Pfannkuchen"), meals.map { it.title })
    }

    // Conflicts

    @Test
    fun keepingMineMakesItPendingOnTheServersVersion() = runTest {
        val id = calendar()
        val seen = syncedMeal(id, "k", "Dal", "2026-12-04T18:30").let {
            it.copy(
                local = mealIcs("k", "Dal", "2026-12-04T18:30") { setServings(2, "2 servings") },
                server = mealIcs("k", "Dal", "2026-12-04T18:30") { setServings(6, "6 servings") },
                serverEtag = "\"k-2\"",
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
            )
        }
        val localId = insert(seen)
        val stored = checkNotNull(repository.meal(localId))

        assertTrue(repository.resolve(stored, Resolution.KEEP_MINE))

        val kept = checkNotNull(repository.meal(localId))
        assertEquals(TaskState.CHANGED, kept.state)
        assertEquals(seen.server, kept.base)
        assertEquals("\"k-2\"", kept.baseEtag)
        assertEquals(2, shown(localId).servings)
        assertFalse(repository.resolve(stored, Resolution.KEEP_MINE))
    }

    @Test
    fun takingTheServersVersionReplacesMine() = runTest {
        val id = calendar()
        val server = mealIcs("k", "Dal", "2026-12-05T18:30")
        val localId = insert(
            syncedMeal(id, "k", "Dal", "2026-12-04T18:30").copy(
                local = mealIcs("k", "Dal", "2026-12-03T18:30"),
                server = server,
                serverEtag = "\"k-2\"",
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
            ),
        )

        repository.resolve(checkNotNull(repository.meal(localId)), Resolution.TAKE_SERVER)

        val taken = checkNotNull(repository.meal(localId))
        assertEquals(TaskState.SYNCED, taken.state)
        assertEquals(server, taken.base)
        assertNull(taken.local)
    }

    @Test
    fun removalConflictsOfferTheSameTwoChoices() = runTest {
        val id = calendar()
        val removedThere = syncedMeal(id, "a", "Dal", "2026-12-04T18:30").copy(
            local = mealIcs("a", "Dal", "2026-12-04T18:30") { setServings(2, "2 servings") },
            state = TaskState.CONFLICT,
            conflict = TaskConflict.DELETED_ON_SERVER,
        )
        val removedHere = syncedMeal(id, "b", "Curry", "2026-12-04T12:30").copy(
            server = mealIcs("b", "Curry rot", "2026-12-04T12:30"),
            serverEtag = "\"b-2\"",
            state = TaskState.CONFLICT,
            conflict = TaskConflict.CHANGED_ON_SERVER_DELETED_HERE,
        )
        val a = insert(removedThere)
        val b = insert(removedHere)
        val c = insert(removedThere.copy(href = "${PLAN_HREF}c.ics"))
        val d = insert(removedHere.copy(href = "${PLAN_HREF}d.ics"))

        repository.resolve(checkNotNull(repository.meal(a)), Resolution.KEEP_MINE)
        repository.resolve(checkNotNull(repository.meal(b)), Resolution.TAKE_SERVER)
        repository.resolve(checkNotNull(repository.meal(c)), Resolution.TAKE_SERVER)
        repository.resolve(checkNotNull(repository.meal(d)), Resolution.KEEP_MINE)

        assertEquals(TaskState.CREATED, repository.meal(a)?.state)
        assertNull(repository.meal(a)?.base)
        assertEquals(TaskState.SYNCED, repository.meal(b)?.state)
        assertEquals("Curry rot", shown(b).summary)
        assertNull(repository.meal(c))
        assertEquals(TaskState.DELETED, repository.meal(d)?.state)
        assertEquals("\"b-2\"", repository.meal(d)?.baseEtag)
    }
}
