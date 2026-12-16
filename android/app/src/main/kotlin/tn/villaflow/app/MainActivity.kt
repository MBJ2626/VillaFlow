package tn.villaflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.Root
import tn.villaflow.app.ui.theme.VillaFlowTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var session: SessionStore

    @Inject lateinit var auth: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { session.state.value == SessionState.Loading }
        enableEdgeToEdge()
        setContent {
            VillaFlowTheme { Root(session, onSignOut = { lifecycleScope.launch { auth.signOut() } }) }
        }
    }

    /** Membership may have changed while the app was in the background. */
    override fun onStart() {
        super.onStart()
        if (session.state.value != SessionState.Loading) session.refresh()
    }
}
