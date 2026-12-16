package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.invitation
import tn.villaflow.app.manager
import tn.villaflow.app.owner
import tn.villaflow.app.ui.home.VillaViewModel
import tn.villaflow.app.ui.onboarding.OnboardingViewModel
import tn.villaflow.app.ui.settings.VillaFormViewModel
import tn.villaflow.app.villa

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class VillaFormsTest {
    private val auth = FakeAuth(true)
    private val villas = FakeVillas()

    // 23:30 UTC on the 31st is already the next day, and the next year, in Tunis.
    private val clock = Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneId.of("Africa/Tunis"))

    private fun TestScope.session() = SessionStore(
        auth,
        villas,
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
    )

    private fun TestScope.form() = VillaFormViewModel(villas, session(), clock, SavedStateHandle())

    private fun writes() = villas.calls.filterNot { it == "myName" || it == "overview" }

    @Test
    fun `resending the same opening balance reuses the operation`() = runTest {
        val form = form()
        villas.failure = AppError.NETWORK
        form.openCashbox("1 500,5")
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, form.submit.value.error)
        form.openCashbox("1500,500")
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        val (first, second) = writes().map { it.split(' ') }
        assertEquals("2027-01-01", first[2])
        assertEquals(first[3], second[3])
    }

    @Test
    fun `another opening balance is another operation`() = runTest {
        val form = form()
        villas.failure = AppError.NETWORK
        form.openCashbox("1500")
        advanceUntilIdle()
        form.openCashbox("1600")
        advanceUntilIdle()
        val (first, second) = writes().map { it.split(' ') }
        assertNotEquals(first[3], second[3])
    }

    @Test
    fun `an empty or zero balance is not sent`() = runTest {
        val form = form()
        listOf("", "0", "0,000", "12,3456").forEach {
            form.openCashbox(it)
            assertEquals(AppError.AMOUNT_INVALID, form.submit.value.error)
        }
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `villa settings accept a zero threshold and an empty address`() = runTest {
        form().updateVilla(" Villa Jasmin ", " ", "0")
        advanceUntilIdle()
        val expected = villa.copy(
            name = "Villa Jasmin",
            address = null,
            lowCashThreshold = BigDecimal("0")
        )
        assertEquals(listOf("update $expected"), writes())
    }

    @Test
    fun `a villa is created once even if the answer is lost`() = runTest {
        villas.mine = null
        val model = OnboardingViewModel(villas, auth, session(), SavedStateHandle())
        villas.failure = AppError.NETWORK
        model.createVilla("Villa Yasmine", "")
        advanceUntilIdle()
        model.createVilla("Villa Yasmine", "")
        model.createVilla("Villa Yasmine", "")
        advanceUntilIdle()
        assertEquals(2, writes().size)
        assertEquals(1, writes().distinct().size)
    }

    @Test
    fun `the next person on the same phone starts afresh`() = runTest {
        villas.mine = null
        val model = OnboardingViewModel(villas, auth, session(), SavedStateHandle())
        model.createVilla("Villa Yasmine", "")
        advanceUntilIdle()
        villas.failure = AppError.NETWORK
        model.createVilla("Villa Yasmine", "")
        advanceUntilIdle()
        model.signOut()
        advanceUntilIdle()
        assertNull(model.submit.value.error)
        model.createVilla("Villa Yasmine", "")
        advanceUntilIdle()
        assertEquals(2, writes().distinct().size)
    }

    @Test
    fun `an invitation replaced meanwhile shows why and reloads the list`() = runTest {
        villas.mine = null
        villas.invitations = listOf(invitation)
        val session = session()
        val model = OnboardingViewModel(villas, auth, session, SavedStateHandle())
        villas.invitations = emptyList()
        // Only the next call fails, which is the acceptance itself.
        villas.failure = AppError.INVITATION_NOT_PENDING
        model.accept(invitation.id)
        advanceUntilIdle()
        assertEquals(AppError.INVITATION_NOT_PENDING, model.submit.value.error)
        assertEquals(SessionState.NeedsVilla(emptyList()), session.state.value)
    }

    @Test
    fun `removing the manager reloads the members`() = runTest {
        villas.overview = VillaOverview(listOf(owner, manager), null, hasOpeningBalance = true)
        val model = VillaViewModel(villas, auth, session())
        model.load()
        advanceUntilIdle()
        assertEquals(manager, model.overview.value.overview?.manager)
        villas.overview = VillaOverview(listOf(owner), null, hasOpeningBalance = true)
        model.removeManager(manager.userId)
        advanceUntilIdle()
        assertNull(model.overview.value.overview?.manager)
    }
}
