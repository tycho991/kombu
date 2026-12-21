package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.LinkedStore
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.StoreSettings
import io.github.tycho991.kombu.nextcloudauth.KOMBU_USER_AGENT
import io.github.tycho991.kombu.osmclient.Bounds
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.GridCell
import io.github.tycho991.kombu.osmclient.MAX_USABLE_ACCURACY_METERS
import io.github.tycho991.kombu.osmclient.OverpassClient
import io.github.tycho991.kombu.osmclient.OverpassFailure
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import io.github.tycho991.kombu.osmclient.StorePlace
import io.github.tycho991.kombu.osmclient.matchStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Where shops near a position come from: the Overpass server at an address (design D5 of store-detection). */
fun interface ShopSource {
    /** The named shops in [bounds], asked of the server at [endpoint]. */
    suspend fun shops(endpoint: String, bounds: Bounds): OverpassResult
}

/** How long a busy Overpass server may take for one answer, in seconds (design D11 of store-detection). */
private const val OVERPASS_READ_TIMEOUT_SECONDS = 60L

/**
 * [ShopSource] over [OverpassClient], on a client derived from [http] that waits longer for a busy server; an
 * address that is no URL gives a failure.
 */
class OverpassShopSource(http: OkHttpClient) : ShopSource {
    private val overpass = http.newBuilder().readTimeout(OVERPASS_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()

    override suspend fun shops(endpoint: String, bounds: Bounds): OverpassResult =
        endpoint.toHttpUrlOrNull()?.let { OverpassClient(overpass, it, KOMBU_USER_AGENT).shops(bounds) }
            ?: OverpassResult.Failure(OverpassFailure.SERVER)
}

/**
 * A store Kombu knows near the device: linked to lists ([links], newest first) or found in OpenStreetMap, with its
 * distance from the last position when there was one.
 */
data class KnownStore(
    override val id: StoreId,
    val name: String,
    val address: String?,
    override val center: GeoPoint,
    override val radiusMeters: Int,
    val links: List<LinkedStore> = emptyList(),
    val distanceMeters: Double? = null,
) : StorePlace {
    /** Whether the store is linked to the list [listId]. */
    fun isLinkedTo(listId: Long?): Boolean = links.any { it.listId == listId }

    /** The store as items record it. */
    val mark: StoreMark get() = StoreMark(id.toString(), name, address, center.latitude, center.longitude)
}

/** How the store of a visit came about (spec "The store of a visit"). */
enum class VisitSource {
    /** Matched by a position. */
    DETECTED,

    /** Chosen by the user in the store sheet. */
    CHOSEN,

    /** The user said "Not in a store". */
    NOT_IN_STORE,
}

/**
 * The current visit (design D5 of store-detection): its [store], how it came about, the stores [nearby] the last
 * position, and whether the last lookup of shops failed. [matched] is the store the last position matched; a
 * position that matches another store or none ends the visit, and so does one after [VISIT_GAP_MILLIS] without any.
 * [number] changes with every new visit and with every other store chosen, so that what was ticked off can be told
 * apart per visit (design D4 of store-order). While
 * [pending], a lookup of the shops around still runs and a nearer shop may come, so a detected [store] is shown but
 * not recorded (design D11). [answeredAt] is the place where the user chose the store or "Not in a store", at the
 * time [answeredWhen]: the position just before, or the first one soon after when there was no recent one. [blind]
 * says that the last position came before the shops around it were known, so that its empty match says little.
 */
data class Visit(
    val number: Long = 0,
    val store: KnownStore? = null,
    val source: VisitSource? = null,
    val nearby: List<KnownStore> = emptyList(),
    val lookupFailed: Boolean = false,
    val matched: StoreId? = null,
    val positioned: Boolean = false,
    val arrived: Boolean = false,
    val pending: Boolean = false,
    val answeredAt: GeoPoint? = null,
    val answeredWhen: Long? = null,
    val blind: Boolean = false,
)

/** Kombu came to the foreground in [store], which is linked to [lists], newest link first (spec "Which list opens"). */
data class Arrival(val store: KnownStore, val lists: List<Long>)

/** How long no lookup of a block follows a failed one, in milliseconds (spec "Limits of the lookup"). */
internal const val LOOKUP_BACKOFF_MILLIS = 5 * 60_000L

/**
 * How long after a position another one is read while Kombu stays in the foreground, in milliseconds (spec "Position
 * only while Kombu is open"); a return to the foreground always reads one.
 */
internal const val MIN_READ_INTERVAL_MILLIS = 60_000L

/**
 * How long without a position ends a visit, in milliseconds (spec "The store of a visit"): the process may live on in
 * the background until the next trip to the same store.
 */
internal const val VISIT_GAP_MILLIS = 60 * 60_000L

/**
 * How near the place of a choice or "Not in a store" a position counts as the same place, in metres (spec "The store
 * of a visit"): wide enough for some jitter of a fix, narrow enough that the shop next door is another place. The
 * fix's accuracy does not widen it, so that an inaccurate fix indoors cannot hold an answer in the next shop.
 */
private const val ANSWER_PLACE_METERS = 20.0

/**
 * How old the last position may be to count as the place of an answer, and how soon after an answer without a place
 * the first position must come to become its place, in milliseconds.
 */
private const val ANSWER_POSITION_MILLIS = 2 * MIN_READ_INTERVAL_MILLIS

/** How many blocks of shops stay in memory. */
private const val CACHED_BLOCKS = 9

/**
 * Finds the store the device is in, only when asked while Kombu is in the foreground (design D5 of
 * store-detection). It keeps the visit and the shops of a few blocks in memory, and the shops of the blocks it
 * loaded in [stored] (design D11); no position.
 */
class StoreDetector(
    private val settings: Flow<StoreSettings>,
    private val linked: Flow<List<LinkedStore>>,
    private val location: LocationSource,
    private val shops: ShopSource,
    private val stored: ShopBlockStore,
    private val now: () -> Long,
) {
    private val mutex = Mutex()

    // Raised by forget without the mutex, so turning off never waits for a lookup; a detection that sees it raised
    // clears what is in memory and neither keeps nor shows what its lookup brings.
    private val generation = AtomicLong()
    private var seenGeneration = 0L
    private val visitState = MutableStateFlow(Visit())
    private val arrivalEvents = MutableSharedFlow<Arrival>(extraBufferCapacity = 1)
    private val blocks = object : LinkedHashMap<GridCell, List<ShopCandidate>>(CACHED_BLOCKS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GridCell, List<ShopCandidate>>) =
            size > CACHED_BLOCKS
    }
    private val failedAt = mutableMapOf<GridCell, Long>()
    private var cachedFrom: String? = null
    private var lastRead: Long? = null
    private val visits = AtomicLong()

    // The last position and the time of the last position or answer; written by the answers too, off the mutex.
    @Volatile private var lastPosition: GeoPoint? = null

    @Volatile private var lastPositionAt: Long? = null

    @Volatile private var lastSeen: Long? = null

    /** The last position when it is recent enough to be the place of an answer; otherwise `null`. */
    private val recentPosition: GeoPoint?
        get() = lastPosition.takeIf { lastPositionAt?.let { now() - it <= ANSWER_POSITION_MILLIS } == true }

    /** The current visit. */
    val visit: StateFlow<Visit> = visitState.asStateFlow()

    /** Arrivals in a linked store, at most one per visit. */
    val arrivals: SharedFlow<Arrival> = arrivalEvents.asSharedFlow()

    /**
     * Reads the position once and updates the visit, when detection is on, agreed for the current server and the
     * precise location is granted; otherwise reads nothing. With [arrival], Kombu has just come to the foreground,
     * and a linked store that has not opened a list in this visit gives an [Arrival]; without it, nothing is read
     * within [MIN_READ_INTERVAL_MILLIS] of the last position. While detection is off, it forgets the visit and the
     * shops, also those kept on the device, in case the process ended before [forget] was done.
     */
    suspend fun detect(arrival: Boolean) = mutex.withLock {
        val latest = generation.get()
        if (latest != seenGeneration) {
            blocks.clear()
            failedAt.clear()
            // Turned off and on again: a position is read at once.
            lastRead = null
            lastPosition = null
            lastPositionAt = null
            lastSeen = null
            seenGeneration = latest
        }
        // A visit ends after an hour without a position or an answer, also when this detection reads none.
        if (lastSeen?.let { now() - it >= VISIT_GAP_MILLIS } == true) {
            lastPosition = null
            lastPositionAt = null
            lastSeen = null
            visitState.update { if (generation.get() == latest) Visit() else it }
        }
        val current = settings.first()
        val due = arrival || lastRead?.let { now() - it >= MIN_READ_INTERVAL_MILLIS } ?: true
        if (!current.enabled) {
            forgetAll()
        } else if (due && current.agreed && location.precise) {
            lastRead = now()
            location.current()?.let { fix -> update(fix, current.endpoint, arrival, since = latest) }
        }
    }

    /**
     * Forgets the visit and every shop, also those kept on the device (spec "No positions are kept"), without waiting
     * for a running detection: that one keeps and shows nothing more.
     */
    suspend fun forget() {
        generation.incrementAndGet()
        visitState.value = Visit()
        stored.delete()
    }

    private suspend fun forgetAll() {
        blocks.clear()
        failedAt.clear()
        if (visitState.value != Visit()) visitState.value = Visit()
        stored.delete()
    }

    /** Makes [store] the store of the visit (spec "The store of a visit"). */
    fun choose(store: KnownStore) {
        val time = now()
        lastSeen = time
        val here = recentPosition
        visitState.update {
            // The store the last position matched counts as this visit's store when a detected visit shows none, as
            // after a cancelled lookup, so choosing it keeps the visit and what it learned; "Not in a store" ended
            // the visit.
            val cancelled = it.store == null && it.source == VisitSource.DETECTED && it.matched == store.id
            val same = it.store?.id == store.id || cancelled
            val number = if (same) it.number else visits.incrementAndGet()
            val answer = it.copy(answeredAt = here, answeredWhen = time)
            answer.copy(number = number, store = store, source = VisitSource.CHOSEN, pending = false)
        }
    }

    /** Clears the store of the visit until a position away from here matches another store or none. */
    fun notInStore() {
        val time = now()
        lastSeen = time
        val here = recentPosition
        visitState.update {
            val answer = it.copy(answeredAt = here, answeredWhen = time)
            answer.copy(store = null, source = VisitSource.NOT_IN_STORE, pending = false)
        }
    }

    /**
     * Updates the visit for [fix] with what is known at once, from memory or the blocks kept on the device, so a
     * linked store never waits for the server, and once more after the lookup when the shops of the block were
     * missing (design D5 step 3 and 4, D11). An arrival waits for the shops of the block or the failure to load
     * them, since a shop nearer than the linked store may still come. Once [forget] raised the generation above
     * [since], nothing is asked, kept or shown. A lookup that does not end, as when the screen that asked goes away,
     * leaves a detected visit without a store, and the next detection reads a position again and continues the visit
     * when it matches the same store.
     */
    private suspend fun update(fix: Fix, endpoint: String, arrival: Boolean, since: Long) {
        if (generation.get() != since) return
        val position = GeoPoint(fix.latitude, fix.longitude)
        val cell = GridCell.of(position)
        useServer(endpoint)
        if (cell !in blocks) stored.read(endpoint, cell)?.let { blocks[cell] = it }
        val known = cell in blocks
        val failed = !known && recentlyFailed(cell)
        val asking = !known && !failed
        val step = Step(fix, position, cell, since, now())
        publish(step, failed = failed, arrival = arrival && !asking, pending = asking)
        if (asking && generation.get() == since) {
            var ended = false
            try {
                val missing = lookUp(cell, endpoint, since)
                publish(step, failed = missing, arrival = arrival, pending = false)
                ended = true
            } finally {
                if (!ended) {
                    lastRead = null
                    // A nearer shop may still have come: no store rather than a guess, until the next detection,
                    // which continues the same visit when it matches the same store.
                    visitState.update { visit ->
                        val current = generation.get() == since && visit.pending &&
                            visit.source == VisitSource.DETECTED
                        if (current) visit.copy(store = null, pending = false) else visit
                    }
                }
            }
        }
    }

    /**
     * Updates the visit for [step]. A position that matches another store or none ends the visit, except at the
     * place of the user's choice or "Not in a store": there the answer holds, whatever the shops loaded later match
     * (spec "The store of a visit"). An answer given before any position goes on with the first one.
     */
    private suspend fun publish(step: Step, failed: Boolean, arrival: Boolean, pending: Boolean) {
        val known = known(linked.first(), shopsAround(step.cell), step.position)
        val match = matchStore(step.position, step.fix.accuracyMeters, known)
        var event: Arrival? = null
        visitState.update { old ->
            event = null
            // Checked in the update, so that a forget between the check and the write cannot be overwritten.
            if (generation.get() != step.since) return@update old
            val blind = pending || failed
            val next = old.after(step, match, known, pending, blind)
                ?: newVisit(visits.incrementAndGet(), match, pending).copy(matched = match?.id, blind = blind)
            event = next.store
                ?.takeIf { arrival && step.fix.usable && !next.arrived && it.links.isNotEmpty() }
                ?.let { Arrival(it, it.links.map(LinkedStore::listId)) }
            next.copy(
                nearby = known,
                lookupFailed = failed,
                positioned = true,
                arrived = next.arrived || event != null,
            )
        }
        if (generation.get() == step.since) {
            lastPosition = step.position
            lastPositionAt = step.time
            lastSeen = step.time
        }
        event?.takeIf { generation.get() == step.since }?.let(arrivalEvents::tryEmit)
    }

    /**
     * Forgets the shops and failures in memory when [endpoint] is another server than before, so the next lookup
     * asks the new one (spec "OpenStreetMap server"); the kept blocks belong to their server already.
     */
    private fun useServer(endpoint: String) {
        if (endpoint != cachedFrom) {
            blocks.clear()
            failedAt.clear()
            cachedFrom = endpoint
        }
    }

    private fun recentlyFailed(cell: GridCell): Boolean =
        failedAt[cell]?.let { now() - it < LOOKUP_BACKOFF_MILLIS } ?: false

    /**
     * Asks for the shops of [cell]'s block; returns whether they are missing because of a failure. Every answer is
     * kept on the device, unless detection was forgotten since [generation][since] in the meantime.
     */
    private suspend fun lookUp(cell: GridCell, endpoint: String, since: Long): Boolean =
        when (val result = shops.shops(endpoint, cell.block)) {
            is OverpassResult.Shops -> {
                blocks[cell] = result.shops
                failedAt.remove(cell)
                stored.write(endpoint, cell, result.shops) { generation.get() == since }
                false
            }

            is OverpassResult.Failure -> {
                failedAt[cell] = now()
                true
            }
        }

    /**
     * The shops of [cell]'s block when they are cached; otherwise those of the cached blocks around it that lie in its
     * block, which those blocks overlap (spec "Limits of the lookup").
     */
    private fun shopsAround(cell: GridCell): List<ShopCandidate> = blocks[cell] ?: NEIGHBOURS
        .flatMap { (rows, columns) -> blocks[GridCell(cell.row + rows, cell.column + columns)].orEmpty() }
        .filter { cell.block.holds(it.center) }
        .distinctBy { it.id }
}

/**
 * What one detection updates the visit for: the [fix], its [position] and [cell], the generation [since], and the
 * [time] of the detection.
 */
private class Step(val fix: Fix, val position: GeoPoint, val cell: GridCell, val since: Long, val time: Long)

/** A new visit with [number] at [match], detected. */
private fun newVisit(number: Long, match: KnownStore?, pending: Boolean) = Visit(
    number,
    store = match,
    source = match?.let { VisitSource.DETECTED },
    pending = pending,
)

/**
 * The visit after the position of [step] matched [match] among [known] (spec "The store of a visit"). The same match
 * continues it, and so does the chosen store anywhere in it. A choice or "Not in a store" also holds at its place,
 * keeping the store matched before, so that the next position in the shop next door still ends it; an answer without
 * a place takes this position as its place when it comes soon after the answer, and ignores a fix too inaccurate to
 * match a store. [blind] says that the shops around [step] are not known. `null` means that a new visit starts.
 */
private fun Visit.after(
    step: Step,
    match: KnownStore?,
    known: List<KnownStore>,
    pending: Boolean,
    blind: Boolean,
): Visit? {
    // A fix too inaccurate to match any store says nothing about an answer, nor about the shops around it.
    if (source.answered && !step.fix.usable) return this
    val place = placeFor(step)
    val atPlace = place != null && place.distanceTo(step.position) <= ANSWER_PLACE_METERS
    val sameMatch = positioned && matched == match?.id
    // A position in the chosen store continues its visit wherever in the store it is.
    val ownStore = match != null && source == VisitSource.CHOSEN && match.id == store?.id
    return when {
        sameMatch || ownStore ->
            continued(match, known, pending).copy(matched = match?.id, answeredAt = place, blind = blind)

        // Held by the place: the store matched before stays. Only "Not in a store" takes a match from loaded shops
        // when none could be had there before; a choice is continued by its own store instead.
        atPlace ->
            continued(match, known, pending).copy(matched = adopting(match, blind), answeredAt = place, blind = blind)

        else -> null
    }
}

/**
 * The place of this visit's answer for [step]: where it was given, or the position of [step] when that comes within
 * [ANSWER_POSITION_MILLIS] of an answer given without a place; `null` without an answer.
 */
private fun Visit.placeFor(step: Step): GeoPoint? = when {
    !source.answered -> null
    answeredAt != null -> answeredAt
    answeredWhen?.let { step.time - it <= ANSWER_POSITION_MILLIS } == true -> step.position
    else -> null
}

/**
 * The match a position held at the place of an answer keeps: the one before, or [match] after "Not in a store" when
 * it comes from loaded shops ([blindNow] is false) and none could be had at the place before, because the shops were
 * not known yet or the answer had no place.
 */
private fun Visit.adopting(match: KnownStore?, blindNow: Boolean): StoreId? = when {
    source != VisitSource.NOT_IN_STORE -> matched

    // An answer without a place has no match there before, whatever an older position somewhere else matched; while
    // the shops of its first position load, it has none yet, so that the position after the lookup takes it.
    answeredAt == null -> match?.id.takeUnless { blindNow }

    matched == null && blind && !blindNow -> match?.id

    else -> matched
}

/** Whether this fix is accurate enough to match a store at all. */
private val Fix.usable: Boolean get() = !accuracyMeters.isNaN() && accuracyMeters <= MAX_USABLE_ACCURACY_METERS

/** Whether the user answered the visit: by a choice or by "Not in a store". */
private val VisitSource?.answered: Boolean get() = this == VisitSource.CHOSEN || this == VisitSource.NOT_IN_STORE

/**
 * This visit going on at a position that matched [match] among [known]: a detected store follows the match, a chosen
 * one takes its newest details, and "Not in a store" stays.
 */
private fun Visit.continued(match: KnownStore?, known: List<KnownStore>, pending: Boolean): Visit {
    val next = when (source) {
        VisitSource.DETECTED -> match
        VisitSource.CHOSEN -> known.firstOrNull { it.id == store?.id } ?: store
        else -> store
    }
    return copy(store = next, pending = pending && source == VisitSource.DETECTED)
}

private val NEIGHBOURS = (-1..1).flatMap { rows -> (-1..1).map { columns -> rows to columns } } - (0 to 0)

private fun Bounds.holds(point: GeoPoint): Boolean = point.latitude in south..north && point.longitude in west..east

/** The linked stores, one per store with all its links, and the shops not linked, each with its distance. */
internal fun known(links: List<LinkedStore>, shops: List<ShopCandidate>, position: GeoPoint?): List<KnownStore> {
    val linked = links.groupBy { it.id }.mapNotNull { (id, group) ->
        val newest = group.first()
        StoreId.parse(id)?.let {
            KnownStore(
                id = it,
                name = newest.name,
                address = newest.address,
                center = GeoPoint(newest.latitude, newest.longitude),
                radiusMeters = newest.radiusMeters,
                links = group,
            )
        }
    }
    val ids = linked.map { it.id }.toSet()
    val found = shops.filter { it.id !in ids }.map {
        KnownStore(
            it.id,
            it.name,
            it.address,
            it.center,
            it.radiusMeters,
        )
    }
    return (linked + found).map { store -> store.copy(distanceMeters = position?.distanceTo(store.center)) }
}
