package tn.villaflow.app.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Whether the phone has a network. Says nothing about the server. */
interface Connectivity {
    val online: StateFlow<Boolean>
}

/** [MEMBERSHIP] when the villa itself or its members changed. */
enum class ChangeSignal { DATA, MEMBERSHIP }

/** What the server announces. It carries no data: the villa is read again, so nothing can be missed. */
interface ChangeSignals {
    /** Also emits once listening has started, for what changed just before. */
    fun changes(villaId: String): Flow<ChangeSignal>
}

/** Sends what waits once the network is back, even when the app is closed. */
fun interface BackgroundSender {
    fun schedule()
}

/** The villa on the phone, and what was entered without network. */
interface VillaStore {
    suspend fun membership(): Pair<Villa, Member>?

    suspend fun remember(villa: Villa, me: Member)

    /** Everything but what still has to be sent. */
    suspend fun forget()

    /** Null until the first reading. */
    fun data(villaId: String, userId: String): Flow<VillaData?>

    /** Replaces the copy with what the server holds. Throws [AppException], and then changes nothing. */
    suspend fun read(villaId: String)

    /** In the order they were entered. */
    suspend fun waiting(userId: String): List<QueuedOperation>

    /** Goes last, and replaces the operation with the same id. */
    suspend fun enqueue(operation: QueuedOperation)

    /** Keeps its place. */
    suspend fun update(operation: QueuedOperation)

    suspend fun remove(operationId: String)
}
