package tn.villaflow.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exit criterion of phase 2, against the local backend: the owner creates the villa and invites the
 * manager, who signs in and sees the same villa. Run `supabase db reset` first, see android/README.md.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OnboardingJourneyTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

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
        waitFor("Invitation en attente")
        signOut()

        signIn("invite")
        waitFor("Votre prénom")
        type("Prénom", "Karim")
        tap("Continuer")
        waitFor("Benja vous invite comme gérant.")
        tap("Rejoindre Villa Les Oliviers")
        waitFor("Karim (vous)")
        compose.onNodeWithText("Villa Les Oliviers").assertExists()
        compose.onNodeWithText("Benja").assertExists()
        compose.onNodeWithText("Finir la mise en place").assertDoesNotExist()
        signOut()
    }

    private fun signIn(login: String, retyping: Boolean = false) {
        waitFor("Se connecter")
        if (retyping) {
            compose.activityRule.scenario.recreate()
            waitFor("Se connecter")
        } else {
            type("Login", login)
        }
        type("Mot de passe", "villaflow-local")
        tap("Se connecter")
    }

    private fun signOut() {
        compose.onNodeWithContentDescription("Paramètres").performClick()
        waitFor("Se déconnecter")
        tap("Se déconnecter")
        waitFor("Se déconnecter ?")
        compose
            .onNode(hasText("Se déconnecter") and hasAnyAncestor(isDialog()))
            .performClick()
        waitFor("Se connecter")
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 15_000)

    private fun type(label: String, text: String) {
        compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text)
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }
}
