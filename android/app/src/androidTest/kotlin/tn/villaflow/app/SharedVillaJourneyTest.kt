package tn.villaflow.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.data.SupabaseReceiptStorage
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.villaToday

/**
 * Scenarios of the test plan where the other member acts at the same moment. The manager uses the app, the
 * owner is a second connection. Each one leaves the balances of the seed as it found them.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SharedVillaJourneyTest : JourneyTest() {
    private val stamp = System.currentTimeMillis()
    private val owner = OtherMember()

    @After
    fun backOnline() {
        airplaneMode(false)
        runBlocking { owner.close() }
    }

    /** Scenarios 4 and 18. */
    @Test
    fun anExpenseRefusedAfterBeingOfflineIsCorrectedFromItsOwnScreen() {
        val title = "Refusée $stamp"
        runBlocking { owner.signIn("proprietaire") }
        signIn("gerant")
        waitFor("À jour")

        airplaneMode(true)
        waitFor("Hors ligne")
        tapIcon("Ajouter une dépense")
        waitFor("Perso gérant")
        type("Montant", "1000")
        type("Intitulé", title)
        tap("Ajouter la dépense")
        waitFor("Enregistré sur ce téléphone. L'envoi se fera au retour du réseau.")
        val spent = runBlocking { owner.addExpense("Avant $stamp", "1500", "cashbox") }
        airplaneMode(false)

        waitFor("1 à corriger")
        compose.onNodeWithText("1 à corriger").performClick()
        waitFor(title)
        waitFor("La caisse ne contient pas assez d'argent pour cette opération.")
        assertEquals("nothing was recorded", 0, runBlocking { owner.expenses(title).size })
        tap("Passer en perso gérant")
        waitFor("À jour")
        tapIcon("Retour")

        val accepted = runBlocking { owner.expenses(title) }.single()
        assertEquals("manager_personal", accepted.text("funding_source"))
        runBlocking {
            owner.voidExpense(accepted.text("id"))
            owner.voidExpense(spent.text("id"))
        }
        signOut()
    }

    /** Scenario 13. */
    @Test
    fun aCorrectionNeverErasesTheOneOfTheOtherMember() {
        val title = "Conflit $stamp"
        val expense =
            runBlocking {
                owner.signIn("proprietaire")
                owner.addExpense(title, "10", "owner_direct")
            }
        signIn("gerant")
        waitFor("Villa Yasmine")
        openTab("Dépenses")
        waitFor(title)
        compose.onNodeWithText(title).performClick()
        waitFor("10,000 DT")
        tapIcon("Modifier la dépense")
        waitFor("Enregistrer")
        runBlocking { owner.changeAmount(expense, "20") }
        compose
            .onNode(hasText("Montant") and hasSetTextAction())
            .performScrollTo()
            .performTextReplacement("30")
        tap("Enregistrer")
        waitFor("L'autre membre vient de modifier cette opération. Voici la version à jour.")
        assertEquals(
            0,
            BigDecimal("20").compareTo(
                BigDecimal(
                    runBlocking {
                        owner.expenses(title)
                    }.single().text("amount")
                )
            )
        )
        runBlocking { owner.voidExpense(expense.text("id")) }
    }

    /** Scenarios 14 and 16. */
    @Test
    fun theManagerOpensAReceiptOfTheOwnerAndReadsTheSameTotal() {
        val title = "Avec reçu $stamp"
        val receipt = DraftReceipt(UUID.randomUUID().toString(), "recu.jpg", "image/jpeg")
        val expense =
            runBlocking {
                owner.signIn("proprietaire")
                owner.addExpense(title, "41.700", "owner_direct").also {
                    SupabaseReceiptStorage(owner.client.storage, owner.client.postgrest).upload(
                        owner.villaId(),
                        OperationRef(OperationType.EXPENSE, it.text("id")),
                        receipt,
                        picture()
                    )
                }
            }
        signIn("gerant")
        waitFor("Villa Yasmine")
        val month = villaToday().toString().take(7)
        val total =
            runBlocking { owner.rows("expenses") }
                .filter { it.text("status") == "active" && it.text("expense_date").startsWith(month) }
                .sumOf { BigDecimal(it.text("amount")) }
        waitFor("${formatAmount(total)} DT")

        openTab("Dépenses")
        waitFor(title)
        compose.onNodeWithText(title).performClick()
        val open =
            SemanticsMatcher("opens recu.jpg") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Ouvrir recu.jpg"
            }
        compose.waitUntilAtLeastOneExists(open, 15_000)
        compose.onNode(open).performScrollTo().performClick()
        // Only the viewer can be closed.
        compose.waitUntilAtLeastOneExists(hasContentDescription("Fermer"), 15_000)
        compose.waitUntilAtLeastOneExists(
            hasContentDescription("recu.jpg") and hasAnyAncestor(isDialog()),
            15_000
        )
        runBlocking { owner.voidExpense(expense.text("id")) }
    }

    /** Scenario 15. The seed is put back: the manager is invited again. */
    @Test
    fun aRemovedMemberLosesTheVillaAtOnce() {
        val manager = OtherMember()
        val (villa, managerId) =
            runBlocking {
                owner.signIn("controle")
                manager.signIn("controle-gerant")
                val members = owner.rows("property_members")
                owner.villaId() to members.single { it.text("role") == "manager" }.text("user_id")
            }
        signIn("controle-gerant")
        waitFor("Villa Contrôle")
        waitFor("À jour")
        // The readings that follow the opening of the app would hide what is tested here.
        Thread.sleep(8_000)
        runBlocking {
            owner.call("remove_member") {
                put("p_property_id", villa)
                put("p_user_id", managerId)
            }
        }
        try {
            // Without touching the phone: the villa leaves the screen within a minute.
            compose.waitUntilDoesNotExist(hasText("Villa Contrôle"), 75_000)
            // A second phone whose access token is still valid for an hour.
            assertTrue(runBlocking { manager.rows("expenses") }.isEmpty())
            assertTrue(runBlocking { manager.rows("properties") }.isEmpty())
        } finally {
            runBlocking {
                val invitation =
                    owner.call("invite_member") {
                        put("p_property_id", villa)
                        put("p_email", "controle-gerant@villaflow.test")
                    }
                manager.call("accept_invitation") { put("p_invitation_id", invitation.text("id")) }
                manager.close()
            }
        }
    }

    private fun picture(): ByteArray {
        val image = android.graphics.Bitmap.createBitmap(60, 80, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.LTGRAY)
        return ByteArrayOutputStream()
            .also { image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
            .toByteArray()
    }
}
