package tn.villaflow.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigDecimal
import java.time.YearMonth
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.villaToday

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CashJourneyTest : JourneyTest() {
    /**
     * Exit criterion of phase 4. The amounts are those computed by hand in
     * supabase/tests/09_fifty_operations.test.sql, which checks them against the database.
     */
    @Test
    fun theAppFindsTheBalancesOfFiftyOperations() {
        signIn("controle")
        waitFor("Villa Contrôle")
        openTab("Caisse")
        waitFor(dinars("1801.061"))
        val month = YearMonth.from(villaToday()).label().replaceFirstChar(Char::uppercase)
        compose.onNode(hasText(month) and hasClickAction()).performClick()
        waitFor("Toutes les dates")
        compose.onNodeWithText("Toutes les dates").performClick()
        // The running balance, which adds up every line, ends on the same amount and starts at the first.
        scrollTo("solde ${amount("1801.061")}")
        scrollTo("solde ${amount("2000")}")
        openTab("Avances")
        waitFor(dinars("275.517"))
        waitFor(amount("708.600"))
        waitFor(amount("433.083"))
        listOf("Parasol" to "123", "Pompe" to "60", "Joint" to "12.017", "Peinture" to "80.500")
            .forEach { (title, remaining) ->
                list().performScrollToNode(hasText(title) and hasText(amount(remaining)))
            }
        openTab("Accueil")
        signOut()
    }

    /** Leaves the cashbox and the advances as the seed made them. */
    @Test
    fun bothMembersShareTheCashboxAndTheAdvances() {
        signIn("proprietaire")
        waitFor("Villa Yasmine")
        openTab("Caisse")
        waitFor(dinars("1906.600"))
        tap("Recharger")
        waitFor("Enregistrer")
        type("Montant", "100,250")
        tap("Enregistrer")
        // The form already announces the new balance before it closes.
        waitFor("Mouvement enregistré")
        waitFor(dinars("2006.850"))

        tap("Ajustement")
        waitFor("Enregistrer")
        type("Montant", "5000")
        type("Motif", "Comptage")
        tap("Enregistrer")
        waitFor("Il reste ${amount("2006.850")} DT en caisse. La sortie ne peut pas dépasser ce montant.")
        // Already there while typing. The form does not close before the server has refused.
        compose.waitUntilAtLeastOneExists(hasText("Enregistrer") and hasClickAction() and isEnabled(), 15_000)
        tapIcon("Fermer")
        waitFor("Quitter")
        compose.onNodeWithText("Quitter").performClick()
        waitFor("Recharger")
        openTab("Accueil")
        signOut()

        signIn("gerant")
        waitFor("Villa Yasmine")
        openTab("Avances")
        waitFor(dinars("257.650"))
        tap("Rembourser")
        waitFor("Rembourser Karim")
        compose
            .onNode(hasText("Montant") and hasSetTextAction())
            .performScrollTo()
            .performTextReplacement("60")
        waitFor("${amount("60")} sur ${amount("60")}")
        tap("Enregistrer le remboursement")
        waitFor(dinars("197.650"))
        openTab("Accueil")
        signOut()

        signIn("proprietaire")
        waitFor("Villa Yasmine")
        openTab("Caisse")
        waitFor(dinars("1946.850"))
        scrollTo("Remboursement d'avances")
        compose.onNodeWithText("Remboursement d'avances").performClick()
        // Oldest first: what was left of the parasol, then part of the next advance.
        waitFor("Parasol")
        waitFor("Terreau")
        cancelOperation("Annuler le remboursement")
        tapIcon("Retour")
        waitFor(dinars("2006.850"))
        scrollTo("Remboursement annulé")

        scrollTo("+${amount("100.250")}")
        compose.onNode(hasText("+${amount("100.250")}") and hasClickAction()).performClick()
        cancelOperation("Annuler le mouvement")
        tapIcon("Retour")
        waitFor(dinars("1906.600"))
        openTab("Avances")
        waitFor(dinars("257.650"))
        openTab("Accueil")
        signOut()
    }

    private fun cancelOperation(action: String) {
        waitFor(action)
        tap(action)
        waitFor("Motif")
        compose.onNode(hasText("Motif") and hasSetTextAction()).performTextInput("Essai")
        compose.onNode(hasText(action) and hasAnyAncestor(isDialog())).performClick()
        waitFor("Motif : Essai")
    }

    private fun list() = compose.onNode(hasScrollToNodeAction())

    private fun scrollTo(text: String) {
        list().performScrollToNode(hasText(text))
    }

    private fun amount(value: String) = formatAmount(BigDecimal(value))

    private fun dinars(value: String) = "${amount(value)} DT"
}
