package tn.villaflow.app.data

import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.SessionRequiredException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlinx.coroutines.CancellationException
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException

/** Runs a server call and turns whatever it throws into an [AppException]. */
internal suspend fun <T> serverCall(block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: AppException) {
    throw e
} catch (e: Exception) {
    throw AppException(errorFor(e), e)
}

/** The server is down, overloaded or restarting: 408, and everything from 500. */
private val temporaryFailures = listOf(HttpStatusCode.RequestTimeout.value) + (500..599)

private fun errorFor(e: Exception): AppError = when (e) {
    is SessionRequiredException -> AppError.NOT_AUTHENTICATED
    is HttpRequestException, is HttpRequestTimeoutException, is IOException -> AppError.NETWORK
    is RestException if (e.statusCode in temporaryFailures) -> AppError.SERVER_UNAVAILABLE
    is AuthRestException -> authError(e.errorCode)
    // Business rules: the RPC puts a stable code in the message.
    is RestException if (e.statusCode == HttpStatusCode.Unauthorized.value) -> AppError.NOT_AUTHENTICATED
    is RestException -> AppError.entries.firstOrNull { it.name == e.error } ?: AppError.UNKNOWN
    else -> AppError.UNKNOWN
}

private fun authError(code: AuthErrorCode?): AppError = when (code) {
    AuthErrorCode.InvalidCredentials -> AppError.CREDENTIALS_INVALID
    AuthErrorCode.OverRequestRateLimit -> AppError.TOO_MANY_ATTEMPTS
    else -> AppError.UNKNOWN
}
