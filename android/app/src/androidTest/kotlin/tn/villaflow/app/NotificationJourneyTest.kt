package tn.villaflow.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 6, with the two members of the seed: the manager comments an expense and corrects the comment,
 * the owner opens it from the notification centre, then reads the report.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class NotificationJourneyTest : JourneyTest() {
    private val stamp = System.currentTimeMillis()

    @Test
    fun theOwnerOpensACommentFromTheNotificationCentre() {
        signIn("gerant")
        waitFor("Villa Yasmine")
        openTab("Dépenses")
        waitFor("Peinture")
        tap("Peinture")
        waitFor("Votre commentaire")
        type("Votre commentaire", "Deux pots $stamp")
        tapIcon("Envoyer le commentaire")
        waitFor("Deux pots $stamp")
        // The comments of previous runs are above.
        compose.onAllNodes(hasText("Modifier")).onLast().performScrollTo().performClick()
        compose
            .onNode(hasText("Deux pots $stamp") and hasSetTextAction() and hasAnyAncestor(isDialog()))
            .performTextReplacement("Trois pots $stamp")
        compose.onNode(hasText("Enregistrer") and hasAnyAncestor(isDialog())).performClick()
        waitFor("Trois pots $stamp")
        tapIcon("Retour")
        openTab("Accueil")
        signOut()

        signIn("proprietaire")
        waitFor("Villa Yasmine")
        val bell = hasContentDescription("notification", substring = true, ignoreCase = true)
        compose.waitUntilAtLeastOneExists(bell, 15_000)
        compose.onNode(bell).performClick()
        val aboutPaint = hasText("Peinture", substring = true)
        compose.waitUntilAtLeastOneExists(aboutPaint, 15_000)
        compose.onAllNodes(aboutPaint).onFirst().performClick()
        waitFor("Trois pots $stamp")
        tapIcon("Retour")
        tapIcon("Retour")
        signOut()
    }

    @Test
    fun theReportFollowsItsPeriodAndFilters() {
        signIn("proprietaire")
        waitFor("Villa Yasmine")
        waitFor("Rapports")
        tap("Rapports")
        waitFor("Dépenses de la période")
        tap("Mois préc.")
        waitFor("Par catégorie")
        tap("Type")
        waitFor("Mouvements de caisse")
        compose.onNode(hasText("Mouvements de caisse")).performClick()
        waitFor("Les entrées et sorties suivent les filtres. Les soldes sont ceux de toute la caisse.")
        tapIcon("Retour")
        signOut()
    }
}
