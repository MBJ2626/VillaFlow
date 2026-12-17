package tn.villaflow.app.domain

import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private val retryDelays = listOf(2, 5, 10, 30, 60).map { it.seconds }

/** The server announces a change only to those who may read it, so never to the person just removed. */
private val membershipCheck = 1.minutes

/** The most important thing to say comes first. */
enum class SyncStatus {
    REFUSED,
    OFFLINE,

    /** There is a network, but the server does not answer. */
    STALE,
    WAITING,
    UPDATING,
    UP_TO_DATE
}

data class SyncState(
    val status: SyncStatus,
    /** [status] may have something more important to say. */
    val online: Boolean = true,
    val waiting: Int = 0,
    val refused: Int = 0,
    val readAt: Instant? = null,
    /** Why the villa could not be read. */
    val error: AppError? = null
)

/** Keeps the phone and the server together while the app is on screen. */
@Singleton
class Synchronizer @Inject constructor(
    private val store: VillaStore,
    private val outbox: Outbox,
    private val connectivity: Connectivity,
    private val signals: ChangeSignals,
    private val session: SessionStore,
    private val villa: CurrentVilla
) {
    private data class Progress(val upToDate: Boolean = false, val error: AppError? = null)

    private val progress = MutableStateFlow(Progress())
    private val reading = Mutex()

    /** Several reasons to synchronize, while one is already under way, lead to a single new one. */
    private val wakes = Channel<Unit>(Channel.CONFLATED)

    val state: Flow<SyncState> =
        combine(connectivity.online, villa.data, progress, ::stateOf).distinctUntilChanged()

    suspend fun currentState(): SyncState = stateOf(connectivity.online.value, villa.now(), progress.value)

    private fun stateOf(online: Boolean, data: VillaData?, progress: Progress): SyncState {
        val waiting = data?.waiting.orEmpty().size
        val refused = data?.refused.orEmpty().size
        val status =
            when {
                refused > 0 -> SyncStatus.REFUSED
                !online -> SyncStatus.OFFLINE
                progress.error != null -> SyncStatus.STALE
                waiting > 0 -> SyncStatus.WAITING
                !progress.upToDate -> SyncStatus.UPDATING
                else -> SyncStatus.UP_TO_DATE
            }
        val error = if (online) progress.error else AppError.NETWORK
        return SyncState(status, online, waiting, refused, data?.readAt, error)
    }

    fun wake() {
        wakes.trySend(Unit)
    }

    /** Runs until cancelled. */
    suspend fun run(): Unit = coroutineScope {
        launch {
            combine(connectivity.online, villaId(), ::Pair).collect { (online, id) ->
                progress.value = Progress()
                if (online && id != null) wake()
            }
        }
        launch { listen() }
        launch {
            while (true) {
                delay(membershipCheck)
                if (connectivity.online.value && session.villa != null) session.refresh()
            }
        }
        var failures = 0
        while (true) {
            if (failures == 0) {
                wakes.receive()
            } else {
                withTimeoutOrNull(retryDelays[minOf(failures, retryDelays.size) - 1]) { wakes.receive() }
            }
            // The network coming back is a wake of its own.
            val failed = connectivity.online.value && synchronize() != null
            failures = if (failed) failures + 1 else 0
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun listen() = combine(connectivity.online, villaId()) { online, id ->
        id.takeIf { online }
    }
        .distinctUntilChanged()
        .flatMapLatest { id -> id?.let(signals::changes) ?: emptyFlow() }
        .collect { signal ->
            if (signal == ChangeSignal.MEMBERSHIP) session.refresh()
            wake()
        }

    private fun villaId() = session.state.map {
        (it as? SessionState.Ready)?.villa?.id
    }.distinctUntilChanged()

    /** Sends what waits, then reads the villa. Gives what went wrong, if anything. */
    suspend fun synchronize(): AppError? {
        val unsent = outbox.send()
        return read() ?: unsent?.also { progress.value = Progress(error = it) }
    }

    /** After a change made here, so that the screen shows it. Tries again later when it fails. */
    suspend fun refresh(): AppError? = read()?.also { wake() }

    /** What a form starts from. Throws when the villa was never read and cannot be now. */
    suspend fun villa(): VillaData {
        villa.now()?.let { return it }
        read()?.let { throw AppException(it) }
        return villa.now() ?: throw AppException(AppError.NOT_A_MEMBER)
    }

    private suspend fun read(): AppError? = reading.withLock {
        val villaId = session.villa?.id ?: return null
        try {
            store.read(villaId)
            progress.value = Progress(upToDate = true)
            null
        } catch (e: AppException) {
            progress.value = Progress(error = e.error)
            if (e.error == AppError.NOT_A_MEMBER) session.refresh()
            e.error
        }
    }

    /** See [Outbox.create]. */
    suspend fun create(operation: NewOperation): Boolean = outbox.create(operation).also { wake() }

    suspend fun retry(queued: QueuedOperation) {
        outbox.retry(queued)
        wake()
    }

    suspend fun delete(queued: QueuedOperation) = outbox.delete(queued)
}
