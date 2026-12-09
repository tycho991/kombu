package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.bugreport.AppState
import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.AreaSync
import io.github.tycho991.kombu.bugreport.BuildType
import io.github.tycho991.kombu.bugreport.Channel
import io.github.tycho991.kombu.bugreport.Screen
import io.github.tycho991.kombu.bugreport.SyncOutcome
import io.github.tycho991.kombu.data.meals.MealSyncStatus
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * What the app state needs from the system (design D6 of in-app-bug-reporter): the build, the device and the app
 * language, all strings the system or the build sets.
 *
 * @property version the app's version name.
 * @property debug whether this is a debug build.
 * @property androidRelease Android's release.
 * @property apiLevel Android's API level.
 * @property manufacturer the device's manufacturer.
 * @property model the device's model.
 */
data class SystemFacts(
    val version: String,
    val debug: Boolean,
    val androidRelease: String,
    val apiLevel: Int,
    val manufacturer: String,
    val model: String,
)

/**
 * Fills the [AppState] of a report (spec bug-reporting, "Contents of the app state") from the sources of the status
 * light: the recipe, task and meal sync status. It reads only outcomes, times and counts, never a name.
 *
 * @param language the app language as a BCP 47 tag, read when the state is made.
 */
class AppStateSource(
    /** The build and the device. */
    val system: SystemFacts,
    private val language: () -> String,
    private val signedIn: Flow<Boolean>,
    private val recipes: Flow<SyncStatus>,
    private val tasks: Flow<TaskSyncStatus>,
    private val meals: Flow<MealSyncStatus>,
) {
    /** The app state now, for a report started on [screen]. */
    suspend fun snapshot(screen: Screen): AppState = appState(
        system,
        language(),
        screen,
        signedIn.first(),
        recipes.first(),
        tasks.first(),
        meals.first(),
    )
}

/** The app state from the given parts; see [AppStateSource]. */
@Suppress("LongParameterList") // One parameter per source of the state, each read once.
fun appState(
    system: SystemFacts,
    language: String,
    screen: Screen,
    signedIn: Boolean,
    recipes: SyncStatus,
    tasks: TaskSyncStatus,
    meals: MealSyncStatus,
): AppState {
    val shopping = tasks.lists.filter { it.list.purpose == TaskListPurpose.SHOPPING }
    val chores = tasks.lists.filter { it.list.purpose == TaskListPurpose.CHORES }
    val syncs = listOf(
        sync(Area.RECIPES, true, recipes.problem, recipes.lastSuccessAt, recipes.pendingCount, recipes.conflictCount),
        sync(
            Area.SHOPPING,
            shopping.isNotEmpty(),
            tasks.problem,
            tasks.lastSuccessAt,
            shopping.sumOf { it.pending },
            shopping.sumOf { it.conflicts },
        ),
        sync(Area.PLAN, meals.calendar != null, meals.problem, meals.lastSuccessAt, meals.pending, meals.conflicts),
        sync(
            Area.HOUSEHOLD,
            chores.isNotEmpty(),
            tasks.problem,
            tasks.lastSuccessAt,
            chores.sumOf { it.pending },
            chores.sumOf { it.conflicts },
        ),
    )
    return AppState(
        version = system.version,
        channel = if (system.version.contains("-dev")) Channel.DEV else Channel.STABLE,
        buildType = if (system.debug) BuildType.DEBUG else BuildType.RELEASE,
        androidRelease = system.androidRelease,
        apiLevel = system.apiLevel,
        manufacturer = system.manufacturer,
        model = system.model,
        language = language,
        screen = screen,
        signedIn = signedIn,
        syncs = if (signedIn) syncs else syncs.map { AreaSync(it.area, SyncOutcome.NOT_USED) },
    )
}

@Suppress("LongParameterList") // The parts of one area's sync line.
private fun sync(
    area: Area,
    used: Boolean,
    problem: SyncProblem?,
    lastSuccessAt: Long?,
    pending: Int,
    conflicts: Int,
): AreaSync {
    val outcome = when {
        !used -> SyncOutcome.NOT_USED
        problem != null -> problem.outcome()
        lastSuccessAt != null -> SyncOutcome.OK
        else -> SyncOutcome.NOT_RUN
    }
    return AreaSync(
        area = area,
        outcome = outcome,
        at = lastSuccessAt.takeIf { outcome == SyncOutcome.OK },
        status = (problem as? SyncProblem.ServerError)?.statusCode?.takeIf { used },
        pending = pending,
        conflicts = conflicts,
    )
}

private fun SyncProblem.outcome(): SyncOutcome = when (this) {
    SyncProblem.Offline -> SyncOutcome.OFFLINE
    is SyncProblem.ServerError -> SyncOutcome.SERVER_ERROR
    SyncProblem.CredentialsRejected -> SyncOutcome.CREDENTIALS_REJECTED
    SyncProblem.CookbookMissing -> SyncOutcome.COOKBOOK_MISSING
    is SyncProblem.CookbookTooOld -> SyncOutcome.COOKBOOK_TOO_OLD
}
