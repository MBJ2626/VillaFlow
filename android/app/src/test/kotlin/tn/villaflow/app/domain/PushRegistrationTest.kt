package tn.villaflow.app.domain

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeConnectivity

@OptIn(ExperimentalCoroutinesApi::class)
class PushRegistrationTest {
    private val auth = FakeAuth(null)
    private val connectivity = FakeConnectivity()
    private val calls = mutableListOf<String>()
    private var firebaseIsDown = false
    private var isAvailable = true

    private val tokens =
        object : PushTokens {
            override val isAvailable get() = this@PushRegistrationTest.isAvailable

            override suspend fun current(): String {
                if (firebaseIsDown) throw IOException("SERVICE_NOT_AVAILABLE")
                return "token"
            }

            override suspend fun forget() {
                calls += "forget"
            }
        }
    private val devices =
        object : DeviceRepository {
            override suspend fun register(token: String) {
                calls += "register $token"
            }
        }
    private val registration = PushRegistration(auth, connectivity, tokens, devices)

    @Test
    fun `the phone follows who is signed in`() = runTest {
        backgroundScope.launch { registration.run() }
        runCurrent()
        assertEquals(emptyList<String>(), calls)
        auth.signedIn.value = true
        runCurrent()
        auth.signedIn.value = false
        runCurrent()
        assertEquals(listOf("register token", "forget"), calls)
    }

    @Test
    fun `what failed is tried again when the network comes back`() = runTest {
        firebaseIsDown = true
        auth.signedIn.value = true
        backgroundScope.launch { registration.run() }
        runCurrent()
        connectivity.online.value = false
        runCurrent()
        firebaseIsDown = false
        connectivity.online.value = true
        runCurrent()
        assertEquals(listOf("register token"), calls)
    }

    @Test
    fun `nothing is asked in a build without Firebase`() = runTest {
        isAvailable = false
        auth.signedIn.value = true
        registration.run()
        assertEquals(emptyList<String>(), calls)
    }
}
