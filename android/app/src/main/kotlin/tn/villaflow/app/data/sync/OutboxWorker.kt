package tn.villaflow.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import tn.villaflow.app.domain.BackgroundSender
import tn.villaflow.app.domain.Outbox
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore

private const val OUTBOX = "outbox"
private const val RETRY_SECONDS = 30L

/** The app sends by itself while it is on screen. This takes over once it is closed. */
class WorkManagerSender @Inject constructor(@param:ApplicationContext private val context: Context) :
    BackgroundSender {
    override fun schedule() {
        val request =
            OneTimeWorkRequestBuilder<OutboxWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_SECONDS, TimeUnit.SECONDS)
                .build()
        // Added behind a run that may have already looked at the queue.
        WorkManager.getInstance(context)
            .enqueueUniqueWork(OUTBOX, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

class OutboxWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun outbox(): Outbox

        fun session(): SessionStore
    }

    override suspend fun doWork(): Result {
        val needs = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        // Nobody signed in: the queue leaves the next time its author opens the app.
        val state = needs.session().state.first { it != SessionState.Loading }
        if (state !is SessionState.Ready) return Result.success()
        return if (needs.outbox().send() == null) Result.success() else Result.retry()
    }
}
