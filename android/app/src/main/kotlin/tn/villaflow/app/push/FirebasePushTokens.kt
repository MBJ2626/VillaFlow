package tn.villaflow.app.push

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import tn.villaflow.app.domain.PushTokens

class FirebasePushTokens @Inject constructor(@ApplicationContext private val context: Context) : PushTokens {
    /** False in a build without google-services.json. */
    override val isAvailable get() = FirebaseApp.getApps(context).isNotEmpty()

    override suspend fun current(): String = FirebaseMessaging.getInstance().token.result()

    override suspend fun forget() {
        FirebaseMessaging.getInstance().deleteToken().result()
    }
}

private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { waiting ->
    addOnCompleteListener { done ->
        val error = done.exception
        when {
            done.isCanceled -> waiting.cancel()
            error != null -> waiting.resumeWithException(error)
            else -> waiting.resume(done.result)
        }
    }
}
