package tn.villaflow.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exit criterion of phase 3, with the two members of the seed: what the owner adds is in the manager's
 * list, the manager corrects it, and the owner sees the correction and its history.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ExpenseJourneyTest : JourneyTest() {
    private val title = "Pompe ${System.currentTimeMillis()}"

    @Test
    fun bothMembersSeeTheSameExpense() {
        signIn("proprietaire")
        waitFor("Villa Yasmine")
        tapIcon("Ajouter une dépense")
        waitFor("Perso gérant")
        tap("Ajouter la dépense")
        type("Montant", "12,5")
        tap("Perso gérant")
        type("Intitulé", title)
        tap("Ajouter la dépense")
        waitFor("Dépense ajoutée")
        openTab("Dépenses")
        waitFor(title)
        openTab("Accueil")
        signOut()

        signIn("gerant")
        waitFor("Villa Yasmine")
        openTab("Dépenses")
        waitFor(title)
        compose.onNodeWithText(title).performClick()
        waitFor("12,500 DT")
        tapIcon("Modifier la dépense")
        waitFor("Enregistrer")
        compose
            .onNode(hasText("Montant") and hasSetTextAction())
            .performScrollTo()
            .performTextReplacement("15")
        tap("Enregistrer")
        waitFor("Montant modifié de 12,500 DT à 15,000 DT par Karim")
        tapIcon("Retour")
        openTab("Accueil")
        signOut()

        signIn("proprietaire")
        waitFor("Villa Yasmine")
        openTab("Dépenses")
        waitFor(title)
        compose.onNodeWithText(title).performClick()
        waitFor("Montant modifié de 12,500 DT à 15,000 DT par Karim")
        tap("Annuler la dépense")
        waitFor("Motif")
        compose.onNode(hasText("Motif") and hasSetTextAction()).performTextInput("Essai")
        compose
            .onNode(hasText("Annuler la dépense") and hasAnyAncestor(isDialog()))
            .performClick()
        waitFor("Motif : Essai")
        tapIcon("Retour")
        openTab("Accueil")
        signOut()
    }
}
