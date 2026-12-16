package tn.villaflow.app.data

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tn.villaflow.app.domain.AuthRepository

class SupabaseAuthRepository @Inject constructor(private val auth: Auth) : AuthRepository {
    override val signedIn: Flow<Boolean?> =
        auth.sessionStatus.map { status ->
            when (status) {
                is SessionStatus.Initializing -> null
                is SessionStatus.NotAuthenticated -> false
                // A failed refresh is a network problem: the session is still there.
                is SessionStatus.Authenticated, is SessionStatus.RefreshFailure -> true
            }
        }

    override suspend fun signIn(email: String, password: String) = serverCall {
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        Unit
    }

    override suspend fun signOut() {
        try {
            auth.signOut(SignOutScope.LOCAL)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The server could not be told; the phone forgets the session anyway.
            auth.clearSession()
        }
    }
}
