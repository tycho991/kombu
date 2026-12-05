package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.LocalMealStore
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskState

/** A [LocalMealStore] in memory with the compare-and-set semantics of the Room store. */
class InMemoryMealStore : LocalMealStore {
    private var plan: PlanCalendar? = null
    private val rows = linkedMapOf<Long, LocalMeal>()
    private var nextId = 1L
    private var seq = 0L
    var lastSuccessAt: Long? = null
    var problem: SyncProblem? = null

    /** Called once at the start of the next [pending], to make a change while a run is going on. */
    var duringPush: (suspend () -> Unit)? = null

    val all: List<LocalMeal> get() = rows.values.toList()

    val current: PlanCalendar? get() = plan

    fun choose(calendar: PlanCalendar): PlanCalendar = calendar.copy(localId = nextId++).also { plan = it }

    fun add(meal: LocalMeal): LocalMeal = meal.copy(localId = nextId++).also { rows[it.localId] = it }

    fun meal(summary: String): LocalMeal? =
        rows.values.firstOrNull { row -> row.shown?.let { VEvent.parse(it)?.summary } == summary }

    fun byHref(href: String): LocalMeal? = rows.values.firstOrNull { it.href == href }

    /** An edit by the user, as `MealRepository` makes it. */
    fun edit(meal: LocalMeal, edited: LocalMeal) {
        rows[meal.localId] = edited
        seq++
    }

    /** A meal planned here and removed before its upload, which `MealRepository` deletes at once. */
    fun drop(meal: LocalMeal) {
        rows.remove(meal.localId)
        seq++
    }

    override suspend fun calendar(): PlanCalendar? = plan

    override suspend fun replaceCalendar(expected: PlanCalendar, updated: PlanCalendar): Boolean {
        val matches = plan == expected
        if (matches) plan = updated.copy(localId = expected.localId)
        return matches
    }

    override suspend fun meals(calendarId: Long): List<LocalMeal> = rows.values.filter { it.calendarId == calendarId }

    override suspend fun pending(): List<LocalMeal> {
        duringPush?.let { change ->
            duringPush = null
            change()
        }
        return rows.values
            .filter { it.state in setOf(TaskState.CREATED, TaskState.CHANGED, TaskState.DELETED) }
            .sortedBy { it.localChangeAt ?: 0 }
    }

    override suspend fun insert(meal: LocalMeal): LocalMeal? =
        if (meal.calendarId != plan?.localId || rows.values.any { it.href == meal.href }) null else add(meal)

    override suspend fun replace(expected: LocalMeal, updated: LocalMeal): Boolean {
        val matches = rows[expected.localId] == expected
        if (matches) rows[expected.localId] = updated.copy(localId = expected.localId)
        return matches
    }

    override suspend fun remove(expected: LocalMeal): Boolean {
        val matches = rows[expected.localId] == expected
        if (matches) rows.remove(expected.localId)
        return matches
    }

    override suspend fun localChangeSeq(): Long = seq

    override suspend fun recordSuccess(at: Long) {
        lastSuccessAt = at
        problem = null
    }

    override suspend fun recordProblem(problem: SyncProblem) {
        this.problem = problem
    }
}
