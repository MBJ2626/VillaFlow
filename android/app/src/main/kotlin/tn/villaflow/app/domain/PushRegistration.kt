package tn.villaflow.app.domain

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Ties this phone to the signed-in person, and unties it when they leave. */
@Singleton
class PushRegistration @Inject constructor(
    private val auth: AuthRepository,
    private val connectivity: Connectivity,
    private val tokens: PushTokens,
    private val devices: DeviceRepository
) {
    /** Runs until cancelled. What fails is tried again when the network comes back or the app starts. */
    suspend fun run() {
        if (!tokens.isAvailable) return
        combine(auth.signedIn, connectivity.online, ::Pair)
            .distinctUntilChanged()
            .collectLatest { (signedIn, online) ->
                if (!online || signedIn == null) return@collectLatest
                try {
                    if (signedIn) devices.register(tokens.current()) else tokens.forget()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The notification centre shows everything anyway.
                }
            }
    }

    /** Firebase replaced the token of this phone. */
    suspend fun onNewToken(token: String) = try {
        devices.register(token)
    } catch (_: AppException) {
        // Signed out, or offline: [run] registers it at the next start.
    }
}
