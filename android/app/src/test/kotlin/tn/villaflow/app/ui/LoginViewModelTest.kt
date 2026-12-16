package tn.villaflow.app.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.ui.login.LoginViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class LoginViewModelTest {
    private val auth = FakeAuth()
    private val model = LoginViewModel(auth)

    @Test
    fun `signs in with a short login and the password as typed`() = runTest {
        model.signIn(" Karim ", " Secret ")
        advanceUntilIdle()
        assertEquals(listOf("signIn karim@villaflow.test  Secret "), auth.calls)
        assertEquals(true, auth.signedIn.value)
    }

    @Test
    fun `asks for what is missing without calling the server`() = runTest {
        model.signIn("", "secret")
        assertEquals(AppError.EMAIL_INVALID, model.submit.value.error)
        model.signIn("karim", "")
        assertEquals(AppError.PASSWORD_REQUIRED, model.submit.value.error)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `a second tap while signing in is ignored`() = runTest {
        model.signIn("karim", "secret")
        model.signIn("karim", "secret")
        advanceUntilIdle()
        assertEquals(1, auth.calls.size)
    }

    @Test
    fun `a wrong password is explained and can be corrected`() = runTest {
        auth.failure = AppError.CREDENTIALS_INVALID
        model.signIn("karim", "wrong")
        advanceUntilIdle()
        assertEquals(AppError.CREDENTIALS_INVALID, model.submit.value.error)
        model.signIn("karim", "secret")
        advanceUntilIdle()
        assertEquals(true, auth.signedIn.value)
    }
}
