package tn.villaflow.app

import android.app.UiModeManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Appearance
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.NotificationSubject
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.ThemeChoice
import tn.villaflow.app.push.tappedNotification
import tn.villaflow.app.ui.Root
import tn.villaflow.app.ui.theme.VillaFlowTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var session: SessionStore

    @Inject lateinit var auth: AuthRepository

    @Inject lateinit var synchronizer: Synchronizer

    @Inject lateinit var notifications: NotificationRepository

    @Inject lateinit var appearance: Appearance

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
        lifecycleScope.launch { appearance.choice.collect(::followOnSystem) }
        setContent {
            val choice by appearance.choice.collectAsStateWithLifecycle()
            val dark = choice.isDark(isSystemInDarkTheme())
            val view = LocalView.current
            // The clock and the battery stay readable above the chosen theme.
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            VillaFlowTheme(dark) {
                Root(
                    session,
                    tapped.collectAsStateWithLifecycle().value,
                    onTappedOpened = { tapped.value = null },
                    onSignOut = { lifecycleScope.launch { auth.signOut() } }
                )
            }
        }
    }

    /**
     * From Android 12, the system also draws the splash screen and the resources of the app in the
     * chosen theme. Before, only what the app draws follows it.
     */
    private fun followOnSystem(choice: ThemeChoice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (choice) {
                ThemeChoice.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeChoice.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeChoice.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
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
