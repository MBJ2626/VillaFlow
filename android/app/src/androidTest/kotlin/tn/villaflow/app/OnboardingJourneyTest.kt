package tn.villaflow.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigDecimal
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.domain.formatAmount

/**
 * Exit criterion of phase 2, against the local backend: the owner creates the villa and invites the
 * manager, who signs in and sees the same villa. Run `supabase db reset` first, see android/README.md.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OnboardingJourneyTest : JourneyTest() {
    @Test
    fun ownerInvitesManagerWhoSeesTheSameVilla() {
        waitFor("Se connecter")
        type("Login", "nouveau")
        type("Mot de passe", "wrong-password")
        tap("Se connecter")
        waitFor("Login ou mot de passe incorrect.")
        signIn("nouveau", retyping = true)

        waitFor("Votre prénom")
        type("Prénom", "Benja")
        tap("Continuer")
        waitFor("Créer votre villa")
        type("Nom de la villa", "Villa Les Oliviers")
        tap("Créer la villa")

        waitFor("Finir la mise en place")
        tap("Indiquer l'argent en caisse")
        waitFor("Montant")
        type("Montant", "1500,500")
        tap("Enregistrer")
        // The previous card stays on screen while the home reloads.
        compose.waitUntilDoesNotExist(hasText("Indiquer l'argent en caisse"), 15_000)
        tap("Inviter le gérant")
        waitFor("Login du gérant")
        type("Login du gérant", "invite")
        tap("Envoyer l'invitation")
        compose.waitUntilDoesNotExist(hasText("Finir la mise en place"), 15_000)
        tapIcon("Paramètres")
        waitFor("Invitation en attente")
        tapIcon("Retour")
        signOut()

        signIn("invite")
        waitFor("Votre prénom")
        type("Prénom", "Karim")
        tap("Continuer")
        waitFor("Benja vous invite comme gérant.")
        tap("Rejoindre Villa Les Oliviers")
        waitFor("Villa Les Oliviers")
        waitFor("${formatAmount(BigDecimal("1500.500"))} DT")
        compose.onNodeWithText("Finir la mise en place").assertDoesNotExist()
        tapIcon("Paramètres")
        waitFor("Karim (vous)")
        compose.onNodeWithText("Benja").assertExists()
        tapIcon("Retour")
        signOut()
    }
}
