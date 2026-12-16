package tn.villaflow.app.domain

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeStore
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.invitation
import tn.villaflow.app.owner
import tn.villaflow.app.villa

@OptIn(ExperimentalCoroutinesApi::class)
class SessionStoreTest {
    private val villas = FakeVillas()
    private val copy = FakeStore()

    private fun TestScope.store(auth: FakeAuth) = SessionStore(
        auth,
        villas,
        copy,
        CoroutineScope(
            backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
        )
    )

    @Test
    fun `waits for the stored session, then asks to sign in`() = runTest {
        val auth = FakeAuth(null)
        val store = store(auth)
        assertEquals(SessionState.Loading, store.state.value)
        auth.signedIn.value = false
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test
    fun `asks for a name first, then for a villa`() = runTest {
        villas.name = " "
        villas.mine = null
        villas.invitations = listOf(invitation)
        val store = store(FakeAuth(true))
        assertEquals(SessionState.NeedsName, store.state.value)
        villas.name = "Karim"
        store.refresh()
        assertEquals(SessionState.NeedsVilla(listOf(invitation)), store.state.value)
    }

    @Test
    fun `a removed manager leaves the villa at the next refresh`() = runTest {
        val store = store(FakeAuth(true))
        assertEquals(SessionState.Ready(villa, owner), store.state.value)
        villas.mine = null
        store.refresh()
        assertEquals(SessionState.NeedsVilla(emptyList()), store.state.value)
    }

    @Test
    fun `no network at start shows a retry, then recovers`() = runTest {
        villas.failure = AppError.NETWORK
        val store = store(FakeAuth(true))
        store.state.test {
            assertEquals(SessionState.Failed(AppError.NETWORK), awaitItem())
            store.refresh()
            assertEquals(SessionState.Ready(villa, owner), expectMostRecentItem())
        }
    }

    @Test
    fun `losing the network later keeps the villa on screen`() = runTest {
        val store = store(FakeAuth(true))
        villas.failure = AppError.NETWORK
        store.refresh()
        assertEquals(SessionState.Ready(villa, owner), store.state.value)
    }

    @Test
    fun `coming back from another app never leaves the villa screens`() = runTest {
        val auth = FakeAuth(true)
        val store = store(auth)
        store.state.test {
            assertEquals(SessionState.Ready(villa, owner), awaitItem())
            // The stored session is read again each time the app returns to the front.
            auth.signedIn.value = null
            auth.signedIn.value = true
            expectNoEvents()
        }
    }

    @Test
    fun `signing out wins over everything`() = runTest {
        val auth = FakeAuth(true)
        val store = store(auth)
        auth.signOut()
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test
    fun `without network, the app opens on the villa it knows`() = runTest {
        copy.membership = villa to owner
        villas.failure = AppError.NETWORK
        assertEquals(SessionState.Ready(villa, owner), store(FakeAuth(true)).state.value)
    }

    @Test
    fun `an expired session that cannot be renewed yet opens on the villa it knows`() = runTest {
        copy.membership = villa to owner
        assertEquals(SessionState.Ready(villa, owner), store(FakeAuth(null)).state.value)
        villas.failure = AppError.NOT_AUTHENTICATED
        assertEquals(SessionState.Ready(villa, owner), store(FakeAuth(true)).state.value)
    }

    @Test
    fun `the villa is remembered, then forgotten when signing out or leaving it`() = runTest {
        val auth = FakeAuth(true)
        val store = store(auth)
        assertEquals(villa to owner, copy.membership)
        villas.mine = null
        store.refresh()
        assertNull(copy.membership)
        villas.mine = villa to owner
        store.refresh()
        auth.signOut()
        assertNull(copy.membership)
    }
}
