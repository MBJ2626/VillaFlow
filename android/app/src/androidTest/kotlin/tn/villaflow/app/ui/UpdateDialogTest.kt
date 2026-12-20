package tn.villaflow.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppUpdate
import tn.villaflow.app.domain.Release
import tn.villaflow.app.domain.UpdateState
import tn.villaflow.app.domain.UpdateStep
import tn.villaflow.app.ui.theme.VillaFlowTheme
import tn.villaflow.app.ui.update.UpdateDialog

class UpdateDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val release = Release(7, "0.7.1", "Corrections.", false, 3_500_000, "", "villaflow-7.apk")
    private var started = 0
    private var putOff = 0

    private fun show(state: UpdateState) = compose.setContent {
        VillaFlowTheme(dark = false) { UpdateDialog(state, onStart = { started++ }, onLater = { putOff++ }) }
    }

    @Test
    fun anOptionalVersionCanBePutOff() {
        show(UpdateState(AppUpdate(release, mandatory = false)))
        compose.onNodeWithText("Version 0.7.1, 3,5 Mo").assertIsDisplayed()
        compose.onNodeWithText("Corrections.").assertIsDisplayed()
        compose.onNodeWithText("Plus tard").performClick()
        compose.onNodeWithText("Mettre à jour").performClick()
        assertEquals(1 to 1, putOff to started)
    }

    @Test
    fun aMandatoryVersionOnlyOffersToInstall() {
        show(UpdateState(AppUpdate(release, mandatory = true)))
        compose.onNodeWithText("Mise à jour nécessaire").assertIsDisplayed()
        compose.onNodeWithText("Plus tard").assertDoesNotExist()
        compose.onNodeWithText("Mettre à jour").assertIsDisplayed()
    }

    @Test
    fun aDownloadShowsItsProgressAndCanBeCancelled() {
        show(UpdateState(AppUpdate(release, mandatory = false), UpdateStep.DOWNLOADING, progress = 0.42f))
        compose.onNodeWithText("Téléchargement : 42 %").assertIsDisplayed()
        compose.onNodeWithText("Annuler").performClick()
        assertEquals(1, putOff)
    }

    @Test
    fun aFailureIsExplained() {
        show(UpdateState(AppUpdate(release, mandatory = false), error = AppError.UPDATE_DAMAGED))
        compose.onNodeWithText("Le fichier reçu est incomplet. Réessayez.").assertIsDisplayed()
        compose.onNodeWithText("Réessayer").performClick()
        assertEquals(1, started)
    }
}
