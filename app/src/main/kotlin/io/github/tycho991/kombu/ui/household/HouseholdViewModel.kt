package io.github.tycho991.kombu.ui.household

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.chores.CatalogChore
import io.github.tycho991.kombu.chores.CatalogRoom
import io.github.tycho991.kombu.chores.ChoreCatalog
import io.github.tycho991.kombu.chores.ChoreLanguage
import io.github.tycho991.kombu.data.account.AccountService
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreRepository
import io.github.tycho991.kombu.data.tasks.ChoreRoom
import io.github.tycho991.kombu.data.tasks.ChoreValues
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.HouseholdPreferences
import io.github.tycho991.kombu.data.tasks.ListStatus
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ScanResult
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import io.github.tycho991.kombu.data.tasks.Tick
import io.github.tycho991.kombu.data.tasks.TickResult
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.ui.shopping.Refused
import io.github.tycho991.kombu.ui.sync.SyncLight
import io.github.tycho991.kombu.ui.sync.syncLight
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** A tick that can still be undone, of the chore [name]. */
data class TickNotice(val name: String, val tick: Tick)

/** What a scanned tag that ticked nothing off says (spec chore-tags). */
sealed interface TagMessage {
    /**
     * The chore [name] was done at [at] less than ten minutes ago: [byYou], or by the person [by], or in another app
     * when [by] is `null`.
     */
    data class JustDone(val name: String, val byYou: Boolean, val by: String?, val at: LocalTime) : TagMessage

    /** The tag's chore is not in the chore list. */
    data object ChoreNotInList : TagMessage

    /** The tag's room [name] is not in the chore list. */
    data class RoomNotInList(val name: String) : TagMessage

    /** The tag cannot be read. */
    data object Unknown : TagMessage
}

/** What the household area shows (spec household-chores). */
data class HouseholdUiState(
    val loading: Boolean = true,
    /** The chore list, or `null` when none is chosen. */
    val list: LocalTaskList? = null,
    /** The rooms with their chores and one-off tasks. */
    val rooms: List<ChoreRoom> = emptyList(),
    /** The day the urgencies are counted on. */
    val today: LocalDate = LocalDate.MIN,
    /** The catalog chores the field suggests for the typed text. */
    val suggestions: List<CatalogChore> = emptyList(),
    /** The catalog's rooms, for starting from the catalog. */
    val catalogRooms: List<CatalogRoom> = emptyList(),
    /** The list's counts, for the status. */
    val counts: ListStatus? = null,
    val lastSuccessAt: Long? = null,
    val problem: SyncProblem? = null,
    val running: Boolean = false,
    /** The status light of the chore list's sync. */
    val light: SyncLight = SyncLight(),
    /** The latest tick, offered for undo. */
    val ticked: TickNotice? = null,
    /** The latest edit Kombu refused to store, to point out once. */
    val refused: Refused? = null,
    /** What the latest scanned tag says, to show once. */
    val tagMessage: TagMessage? = null,
    /** The room a scanned tag asks to open, until the screen opened it. */
    val roomToOpen: String? = null,
    /** The chore of a scanned tag, about which the area asks whether to tick it off (spec chore-tags). */
    val scanQuestion: Chore? = null,
    /** Whether a room shows the hint about swiping a chore; `false` until the stored choice is known (design D5). */
    val swipeHint: Boolean = false,
) {
    /** Whether the user may add, tick off and edit chores (spec "Read-only and gone chore lists"). */
    val editable: Boolean get() = list != null && list.writable && list.state == TaskListState.ACTIVE

    /** Whether the list holds no chore yet, so that the area offers the catalog (spec "Starting from the catalog"). */
    val noChores: Boolean get() = rooms.none { room -> room.chores.any { !it.oneOff } }

    /** The names of the rooms in use, for the chore sheet. */
    val roomNames: List<String> get() = rooms.mapNotNull { it.name }
}

/**
 * The household area (design D5 and D12 of household-chores): the rooms of the chore list with progress, ticking off
 * with undo, adding and editing chores with catalog suggestions, and starting from the catalog. Every edit is stored
 * at once, also without network; a tick reaches the sync only once its undo offer is over.
 */
// Each public function is one action of the household screen; splitting the view model would split the one screen
// state they all change.
@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdViewModel(
    private val chores: ChoreRepository,
    private val choreLists: ChoreListRepository,
    private val accounts: AccountService,
    private val sync: SyncControl,
    status: Flow<TaskSyncStatus>,
    private val catalogs: ChoreCatalogs,
    locale: Locale,
    private val clock: () -> Long,
    private val zone: () -> ZoneId,
    /** Runs a block while no sync runs, so that an undo never meets the upload of its own tick. */
    private val withoutSync: suspend (suspend () -> Unit) -> Unit = { it() },
    /** Scanned tags for the area, each taken once (design D3 of chores-by-tag). */
    private val requests: HouseholdRequests = HouseholdRequests(),
    /** What the area remembers on this device, such as the dismissed swipe hint (design D5 of room-tiles). */
    private val preferences: HouseholdPreferences? = null,
) : ViewModel() {
    private val language = ChoreLanguage.of(locale)
    private val catalog = MutableStateFlow<ChoreCatalog?>(null)
    private val screen = MutableStateFlow(Screen())

    /** The day urgency and due labels are counted from; [refreshDay] moves it on after midnight. */
    private val day = MutableStateFlow(today())

    init {
        viewModelScope.launch { catalog.value = catalogs.catalog(language) }
    }

    /**
     * Takes the scanned tags for the area as long as the caller runs it. Only the household area on screen calls it, so
     * that one further down the back stack never takes a scan meant for the one on top (design D2 of
     * tag-scan-keeps-screens). A taken tag is handled in the view model's scope, so that leaving the screen does not
     * cut it short.
     */
    suspend fun takeRequests() {
        requests.pending.filterNotNull().collect { requests.take()?.let { viewModelScope.launch { scanned(it) } } }
    }

    private val list: Flow<LocalTaskList?> = choreLists.list()

    private val rooms: Flow<Pair<LocalDate, List<ChoreRoom>>> = combine(
        list,
        day,
        ::Pair,
    ).flatMapLatest { (chosen, today) ->
        chosen?.let { chores.rooms(it.localId, today).map { rooms -> today to rooms } } ?: flowOf(today to emptyList())
    }

    /** Whether to show the swipe hint: not until the stored choice is known (design D5 of room-tiles). */
    private val hint: Flow<Boolean> =
        preferences?.swipeHintSeen?.map { !it }?.onStart { emit(false) } ?: flowOf(false)

    /** The state of the screen. */
    val state: StateFlow<HouseholdUiState> =
        combine(list, rooms, status, sync.running, combine(screen, catalog, hint, ::Triple)) {
                chosen,
                (today, rooms),
                synced,
                running,
                (current, catalog, swipeHint),
            ->
            val counts = synced.lists.firstOrNull { it.list.localId == chosen?.localId }
            val shown = HouseholdUiState(
                loading = false,
                list = chosen,
                rooms = rooms,
                today = today,
                catalogRooms = catalog?.rooms.orEmpty(),
                counts = counts,
                lastSuccessAt = synced.lastSuccessAt,
                problem = synced.problem,
                running = running,
                light = syncLight(
                    running = running,
                    problem = synced.problem,
                    pending = counts?.pending ?: 0,
                    attention = (counts?.conflicts ?: 0) + (counts?.refused ?: 0),
                ),
                ticked = current.ticked,
                refused = current.refused,
                tagMessage = current.tagMessage,
                roomToOpen = current.roomToOpen,
                scanQuestion = current.scanQuestion,
                swipeHint = swipeHint && !current.hintDismissed,
            )
            val typed = current.input.trim()
            val offered = current.focused && shown.editable
            shown.copy(
                suggestions = if (offered && typed.isNotEmpty() && catalog != null) {
                    val existing = rooms.flatMap { room -> room.chores.map { it.name } }
                    catalog.find(typed, existing).take(MAX_SUGGESTIONS)
                } else {
                    emptyList()
                },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HouseholdUiState())

    /** Tells the field's [text] and whether it is [focused], for the suggestions. */
    fun input(text: String, focused: Boolean) {
        screen.update { it.copy(input = text, focused = focused) }
    }

    /**
     * Ticks off [chore] by the signed-in person now (spec "Ticking off a chore"). The tick is offered for undo; it
     * reaches the sync when the offer ends without undo, so that an undone tick is never uploaded.
     */
    fun tick(chore: Chore) {
        screen.value.ticked?.let { endTick(it, undone = false) }
        viewModelScope.launch {
            when (val result = chores.tick(chore.localId, person())) {
                is TickResult.Done -> screen.update { it.copy(ticked = TickNotice(chore.name, result.tick)) }
                is TickResult.Refused -> refuse(chore.name, result.reason)
            }
        }
    }

    /** Dismisses the hint about swiping a chore on this device for good (spec "Swipe hint"). */
    fun dismissSwipeHint() {
        screen.update { it.copy(hintDismissed = true) }
        val preferences = preferences ?: return
        viewModelScope.launch { preferences.dismissSwipeHint() }
    }

    /**
     * Ends the undo offer of the tick [shown]: [undone] takes it back, otherwise it goes to the sync. An offer that
     * already ended, because a newer tick replaced it, stays ended.
     */
    fun endTick(shown: TickNotice, undone: Boolean) {
        if (screen.value.ticked != shown) return
        screen.update { it.copy(ticked = null) }
        if (undone) {
            viewModelScope.launch {
                withoutSync { chores.undo(shown.tick) }
                // A tick a sync uploaded before the undo leaves its removal to upload.
                if (chores.hasPending(shown.tick.after.listId)) sync.afterLocalChange()
            }
        } else {
            sync.afterLocalChange()
        }
    }

    /** Counts urgency and due dates from the current day, as after the screen comes back past midnight. */
    fun refreshDay() {
        day.value = today()
    }

    /** Adds a chore with [values] (spec "Adding a chore"). */
    fun add(values: ChoreValues) {
        val list = state.value.list ?: return
        edit(values.name) { chores.add(list.localId, values) }
    }

    /** Changes [chore] to [values] (spec "Editing and deleting a chore"). */
    fun change(chore: Chore, values: ChoreValues) {
        edit(chore.name) { chores.change(chore.localId, values) }
    }

    /** Deletes [chore]; its completions stay. */
    fun delete(chore: Chore) {
        edit(chore.name) { chores.delete(chore.localId) }
    }

    /** Renames the room [from] to [to] (spec "Renaming a room"). */
    fun renameRoom(from: String?, to: String) {
        val list = state.value.list ?: return
        val name = to.trim()
        if (name.isEmpty() || name == from) return
        viewModelScope.launch {
            if (chores.renameRoom(list.localId, from, name) > 0) sync.afterLocalChange()
        }
    }

    /** Adds the chores of the catalog [rooms] (spec "Starting from the catalog"). */
    fun startFromCatalog(rooms: List<CatalogRoom>) {
        val list = state.value.list ?: return
        if (rooms.isEmpty()) return
        edit(list.name.orEmpty()) { chores.startFromCatalog(list.localId, rooms) }
    }

    /**
     * Ends pointing out the refused edit [shown], once its notice was shown. A newer refusal that arrived meanwhile
     * stays, so its notice still shows.
     */
    fun endRefusal(shown: Refused) {
        screen.update { if (it.refused == shown) it.copy(refused = null) else it }
    }

    /** Ends showing the tag message [shown]; a newer one that arrived meanwhile stays. */
    fun endTagMessage(shown: TagMessage) {
        screen.update { if (it.tagMessage == shown) it.copy(tagMessage = null) else it }
    }

    /** Tells that the screen opened the room a scanned tag asked for. */
    fun roomOpened() {
        screen.update { it.copy(roomToOpen = null) }
    }

    /**
     * Ticks off the chore [asked] about after a scan, once the user confirmed it (spec chore-tags, "Scanning a
     * chore's tag"), with the same undo offer as a tick. A question about another chore that came meanwhile stays.
     */
    fun confirmScan(asked: Chore) {
        screen.update { if (it.scanQuestion == asked) it.copy(scanQuestion = null) else it }
        viewModelScope.launch {
            screen.value.ticked?.let { endTick(it, undone = false) }
            val me = person()
            when (val result = chores.scan(asked.listId, asked.uid, me)) {
                is ScanResult.Done -> screen.update { it.copy(ticked = TickNotice(result.name, result.tick)) }
                else -> show(result, me)
            }
        }
    }

    /** Drops the question about the chore [asked]; nothing is recorded. */
    fun cancelScan(asked: Chore) {
        screen.update { if (it.scanQuestion == asked) it.copy(scanQuestion = null) else it }
    }

    /** Syncs at once. */
    fun syncNow() {
        sync.syncNow()
    }

    override fun onCleared() {
        // A tick whose offer was cut short by leaving the area still goes to the sync.
        if (screen.value.ticked != null) sync.afterLocalChange()
    }

    private data class Screen(
        val input: String = "",
        val focused: Boolean = false,
        val ticked: TickNotice? = null,
        val refused: Refused? = null,
        val tagMessage: TagMessage? = null,
        val roomToOpen: String? = null,
        val scanQuestion: Chore? = null,
        /** Whether the swipe hint was dismissed in this session, also when storing that failed. */
        val hintDismissed: Boolean = false,
    )

    /**
     * Acts on a scanned tag (spec chore-tags, design D3 of chores-by-tag). Without a chosen chore list the area
     * shows its offer to choose one, and the tag is dropped.
     */
    private suspend fun scanned(request: TagRequest) {
        if (request == TagRequest.Unknown) {
            screen.update { it.copy(tagMessage = TagMessage.Unknown) }
            return
        }
        val list = choreLists.list().first() ?: return
        when (request) {
            is TagRequest.Chore -> scanChore(list.localId, request.uid)

            is TagRequest.Room -> {
                val found = chores.hasRoom(list.localId, request.name)
                screen.update {
                    if (found) {
                        it.copy(roomToOpen = request.name)
                    } else {
                        it.copy(tagMessage = TagMessage.RoomNotInList(request.name))
                    }
                }
            }

            TagRequest.Unknown -> Unit
        }
    }

    /**
     * Asks whether to tick off the chore [uid] of a scanned tag, or says why it cannot be: just done, not in the list
     * or refused (design D3 of chores-by-tag). Nothing is stored before the user confirms.
     */
    private suspend fun scanChore(listId: Long, uid: String) {
        when (val result = chores.checkScan(listId, uid)) {
            is ScanResult.Ready -> screen.update { it.copy(scanQuestion = result.chore) }

            // An open question about another chore stays.
            else -> show(result, person())
        }
    }

    /** Shows why a scan ticked nothing off; [me] is the signed-in person. */
    private fun show(result: ScanResult, me: DonePerson?) {
        when (result) {
            is ScanResult.JustDone -> {
                val by = result.login?.let { result.displayName ?: it }
                val at = result.at.atZone(zone()).toLocalTime()
                val message = TagMessage.JustDone(result.name, me != null && result.login == me.login, by, at)
                screen.update { it.copy(tagMessage = message) }
            }

            ScanResult.NotInList -> screen.update { it.copy(tagMessage = TagMessage.ChoreNotInList) }

            is ScanResult.Refused -> refuse(result.name, result.reason)

            is ScanResult.Ready, is ScanResult.Done -> Unit
        }
    }

    /** The signed-in person, with the display name, or the login name where it is unknown (design D8). */
    private suspend fun person(): DonePerson? = accounts.account.first()?.loginName?.let { login ->
        DonePerson(login, accounts.displayName.first()?.takeIf(String::isNotBlank) ?: login)
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()

    /** Stores an edit of the chore [name] with [block]; a refused one becomes a notice naming it. */
    private fun edit(name: String, block: suspend () -> EditResult) {
        viewModelScope.launch {
            val result = block()
            if (result is EditResult.Done) sync.afterLocalChange() else refuse(name, result)
        }
    }

    private fun refuse(name: String, result: EditResult) {
        result.refusal()?.let { reason -> screen.update { it.copy(refused = Refused(name, reason)) } }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MAX_SUGGESTIONS = 5
    }
}
