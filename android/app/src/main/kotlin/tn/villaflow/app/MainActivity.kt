package tn.villaflow.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.NotificationSubject
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.push.tappedNotification
import tn.villaflow.app.ui.Root
import tn.villaflow.app.ui.theme.VillaFlowTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var session: SessionStore

    @Inject lateinit var auth: AuthRepository

    @Inject lateinit var synchronizer: Synchronizer

    @Inject lateinit var notifications: NotificationRepository

    /** What a notification outside the app was about, until it is on screen. */
    private val tapped = MutableStateFlow<NotificationSubject?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { session.state.value == SessionState.Loading }
        enableEdgeToEdge()
        // Recreated, for example by a rotation: the notification is already open.
        if (savedInstanceState == null) openFrom(intent)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { synchronizer.run() } }
        setContent {
            VillaFlowTheme {
                Root(
                    session,
                    tapped.collectAsStateWithLifecycle().value,
                    onTappedOpened = { tapped.value = null },
                    onSignOut = { lifecycleScope.launch { auth.signOut() } }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        val notification = intent.tappedNotification() ?: return
        tapped.value = notification.subject
        lifecycleScope.launch {
            try {
                notifications.markRead(notification.id)
            } catch (_: AppException) {
                // It stays unread in the app, which is harmless.
                return@launch
            }
        }
    }

    /** Membership may have changed while the app was in the background. */
    override fun onStart() {
        super.onStart()
        synchronizer.wake()
        if (session.state.value != SessionState.Loading) session.refresh()
    }
}
