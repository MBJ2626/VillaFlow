package tn.villaflow.app

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource

/** Only for the accounts of supabase/seed.sql. */
const val LOCAL_PASSWORD = "villaflow-local"

/** What a person does on any screen. Runs against the local backend, see android/README.md. */
@OptIn(ExperimentalTestApi::class)
abstract class JourneyTest {
    /** Before the app opens: the question of the system would hide it. */
    @get:Rule(order = 0)
    val allowed =
        object : ExternalResource() {
            override fun before() {
                // A manual check may have left an account in euros.
                InstrumentationRegistry.getInstrumentation().targetContext
                    .getSharedPreferences("currency", Context.MODE_PRIVATE)
                    .edit(commit = true) { clear() }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
                InstrumentationRegistry.getInstrumentation().uiAutomation
                    .grantRuntimePermission("tn.villaflow.app", Manifest.permission.POST_NOTIFICATIONS)
            }
        }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** The session of a previous run, or of a manual check, is kept by the app. */
    @Before
    fun startSignedOut() {
        val settings = hasContentDescription("Paramètres")
        compose.waitUntilAtLeastOneExists(hasText("Se connecter") or settings, 15_000)
        if (compose.onAllNodes(settings).fetchSemanticsNodes().isNotEmpty()) signOut()
    }

    protected fun signIn(login: String, retyping: Boolean = false) {
        waitFor("Se connecter")
        if (retyping) {
            compose.activityRule.scenario.recreate()
            waitFor("Se connecter")
        } else {
            type("Login", login)
        }
        type("Mot de passe", LOCAL_PASSWORD)
        tap("Se connecter")
    }

    protected fun signOut() {
        compose.onNodeWithContentDescription("Paramètres").performClick()
        waitFor("Se déconnecter")
        tap("Se déconnecter")
        waitFor("Se déconnecter ?")
        compose
            .onNode(hasText("Se déconnecter") and hasAnyAncestor(isDialog()))
            .performClick()
        waitFor("Se connecter")
    }

    protected fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 15_000)

    protected fun type(label: String, text: String) {
        compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text)
    }

    protected fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    /** For what does not scroll: the tabs, and the buttons that only have an icon. */
    protected fun tapIcon(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
    }

    protected fun openTab(name: String) {
        // The cards of the home screen have the same names.
        compose.onNode(hasText(name) and isSelectable()).performClick()
    }

    protected fun airplaneMode(on: Boolean) {
        val command = "cmd connectivity airplane-mode ${if (on) "enable" else "disable"}"
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
