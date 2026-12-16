package tn.villaflow.app

import android.net.ConnectivityManager
import android.net.Network
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.minimalConfig
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.realtime
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.data.sync.RealtimeSignals
import tn.villaflow.app.ui.villaToday

private const val LIMIT = 5_000L

/**
 * Exit criterion of phase 5: an expense entered in airplane mode reaches the other member once, less than
 * five seconds after the network is back. The manager uses the app; the owner is a second connection,
 * which listens and reads as another phone would.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OfflineJourneyTest : JourneyTest() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val title = "Hors ligne ${System.currentTimeMillis()}"
    private val owner =
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) { minimalConfig() }
            install(Postgrest)
            install(Realtime)
        }

    @After
    fun backOnline() {
        airplaneMode(false)
        scope.cancel()
        runBlocking { owner.close() }
    }

    @Test
    fun anExpenseEnteredInAirplaneModeReachesTheOtherMemberOnce() {
        signIn("gerant")
        waitFor("Villa Yasmine")
        waitFor("À jour")
        val seenByOwner = listenAsOwner()

        airplaneMode(true)
        waitFor("Hors ligne")
        tapIcon("Ajouter une dépense")
        waitFor("Perso gérant")
        type("Montant", "7,250")
        type("Intitulé", title)
        tap("Ajouter la dépense")
        waitFor("Enregistré sur ce téléphone. L'envoi se fera au retour du réseau.")
        openTab("Dépenses")
        waitFor(title)
        waitFor("En attente")
        compose.onNodeWithText(title).performClick()
        waitFor("En attente d'envoi. Vous pourrez la modifier, la commenter ou l'annuler une fois envoyée.")
        tapIcon("Retour")
        assertEquals("nothing left the phone", 0, runBlocking { ownerExpenses().size })

        val back = AtomicLong()
        onNetwork { back.compareAndSet(0, SystemClock.elapsedRealtime()) }
        airplaneMode(false)
        val seenAt = runBlocking { withTimeout(60_000) { seenByOwner.first { it != null }!! } }
        report("phone to other member", seenAt - back.get())
        compose.waitUntilDoesNotExist(hasText("En attente"), 15_000)
        waitFor(title)

        // The other direction, with the app on screen and untouched.
        val answer = "Réponse ${System.currentTimeMillis()}"
        val sentAt = runBlocking { createAsOwner(answer) }
        waitFor(answer)
        report("other member to phone", SystemClock.elapsedRealtime() - sentAt)

        assertEquals("once, whoever sent it", 1, runBlocking { ownerExpenses().size })
        openTab("Accueil")
        signOut()
    }

    private fun report(what: String, milliseconds: Long) {
        Log.i("OfflineJourney", "$what: $milliseconds ms")
        assertTrue("$what took $milliseconds ms", milliseconds in 0 until LIMIT)
    }

    /** When the expense is in what the owner reads, after an announcement. */
    private fun listenAsOwner() = MutableStateFlow<Long?>(null).also { seen ->
        val listening = MutableStateFlow(0)
        val villaId =
            runBlocking {
                owner.auth.signInWith(Email) {
                    email = "proprietaire@villaflow.test"
                    password = LOCAL_PASSWORD
                }
                owner.postgrest.from("properties").select().decodeList<JsonObject>().single().text("id")
            }
        scope.launch {
            RealtimeSignals(owner.realtime).changes(villaId).collect {
                if (ownerExpenses().isNotEmpty()) {
                    seen.compareAndSet(null, SystemClock.elapsedRealtime())
                }
                listening.value++
            }
        }
        runBlocking { withTimeout(20_000) { listening.first { it >= 2 } } }
    }

    private suspend fun ownerExpenses(): List<JsonObject> = owner.postgrest.from("expenses").select {
        filter { eq("title", title) }
    }.decodeList()

    private suspend fun createAsOwner(title: String): Long {
        val model = ownerExpenses().single()
        owner.postgrest.rpc(
            "create_expense",
            buildJsonObject {
                put(
                    "p_payload",
                    buildJsonObject {
                        put("property_id", model.text("property_id"))
                        put("category_id", model.text("category_id"))
                        put("title", title)
                        put("amount", "3.500")
                        put("expense_date", villaToday().toString())
                        put("funding_source", "owner_direct")
                    }
                )
                put("p_client_op_id", UUID.randomUUID().toString())
            }
        )
        return SystemClock.elapsedRealtime()
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun airplaneMode(on: Boolean) {
        val command = "cmd connectivity airplane-mode ${if (on) "enable" else "disable"}"
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun onNetwork(action: () -> Unit) = instrumentation.targetContext
        .getSystemService(ConnectivityManager::class.java)
        .registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = action()
            }
        )
}
