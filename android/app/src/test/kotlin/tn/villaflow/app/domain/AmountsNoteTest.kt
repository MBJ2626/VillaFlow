package tn.villaflow.app.domain

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AmountsNoteTest {
    private val readAt = Instant.parse("2027-01-01T15:05:00Z")

    @Test
    fun `nothing is said once the server has everything`() {
        assertNull(SyncState(SyncStatus.UP_TO_DATE, readAt = readAt).amountsNote())
        assertNull(SyncState(SyncStatus.UPDATING, readAt = readAt).amountsNote())
    }

    @Test
    fun `operations not sent yet come first, online or not`() {
        assertEquals(AmountsNote.NotSent(2), SyncState(SyncStatus.WAITING, waiting = 2).amountsNote())
        assertEquals(
            AmountsNote.NotSent(1),
            SyncState(SyncStatus.OFFLINE, online = false, waiting = 1, readAt = readAt).amountsNote()
        )
    }

    @Test
    fun `without the server, the amounts are those of the last reading`() {
        assertEquals(
            AmountsNote.ReadAt(readAt),
            SyncState(SyncStatus.OFFLINE, online = false, readAt = readAt).amountsNote()
        )
        assertEquals(AmountsNote.ReadAt(readAt), SyncState(SyncStatus.STALE, readAt = readAt).amountsNote())
        assertEquals(AmountsNote.NeverRead, SyncState(SyncStatus.OFFLINE, online = false).amountsNote())
    }

    @Test
    fun `refused operations are already left out of the amounts`() {
        assertNull(SyncState(SyncStatus.REFUSED, refused = 1, readAt = readAt).amountsNote())
    }
}
