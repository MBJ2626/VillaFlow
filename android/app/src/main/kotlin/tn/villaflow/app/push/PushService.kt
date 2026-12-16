package tn.villaflow.app.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.PushRegistration
import tn.villaflow.app.domain.Synchronizer

@AndroidEntryPoint
class PushService : FirebaseMessagingService() {
    @Inject lateinit var registration: PushRegistration

    @Inject lateinit var synchronizer: Synchronizer

    @Inject lateinit var scope: CoroutineScope

    override fun onNewToken(token: String) {
        scope.launch { registration.onNewToken(token) }
    }

    /** Only called while the app is on screen. */
    override fun onMessageReceived(message: RemoteMessage) {
        val shown = message.notification ?: return
        show(this, shown.title.orEmpty(), shown.body.orEmpty(), message.data)
        synchronizer.wake()
    }
}
