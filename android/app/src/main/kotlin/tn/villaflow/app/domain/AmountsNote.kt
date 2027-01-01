package tn.villaflow.app.domain

import java.time.Instant

/** What the home says above its amounts while they are not those of the server. */
sealed interface AmountsNote {
    /** The amounts already count operations this phone has not sent. */
    data class NotSent(val count: Int) : AmountsNote

    /** The server cannot be reached: the amounts are those read at [at]. */
    data class ReadAt(val at: Instant) : AmountsNote

    /** The server was never reached from this phone. */
    data object NeverRead : AmountsNote
}

/** Null when the amounts are the server's. A refused operation counts nowhere, so it needs no note here. */
fun SyncState.amountsNote(): AmountsNote? = when {
    waiting > 0 -> AmountsNote.NotSent(waiting)
    status == SyncStatus.OFFLINE || status == SyncStatus.STALE -> readAt?.let(AmountsNote::ReadAt)
        ?: AmountsNote.NeverRead
    else -> null
}
