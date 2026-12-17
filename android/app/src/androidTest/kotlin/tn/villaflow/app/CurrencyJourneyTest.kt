package tn.villaflow.app

import androidx.compose.ui.test.hasText
import org.junit.Test

class CurrencyJourneyTest : JourneyTest() {
    private fun choose(currency: String) {
        tapIcon("Paramètres")
        waitFor(currency)
        tap(currency)
        tapIcon("Retour")
        waitFor("Villa Yasmine")
    }

    @Test
    fun amountsTurnToEurosAndBackForThisPersonOnly() {
        signIn("proprietaire")
        waitFor("Villa Yasmine")
        choose("Euro (€)")
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText("€", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        signOut()

        signIn("gerant")
        waitFor("Villa Yasmine")
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText("DT", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasText("€", substring = true)).fetchSemanticsNodes().let { check(it.isEmpty()) }
        signOut()

        signIn("proprietaire")
        waitFor("Villa Yasmine")
        choose("Dinar (DT)")
        signOut()
    }
}
