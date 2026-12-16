package tn.villaflow.app.data.receipts

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.auth.Auth
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.ReceiptStorage
import tn.villaflow.app.domain.UploadState

/** Also stored as a work tag, the only part of a request that WorkManager lets us read back. */
@Serializable
private data class Upload(
    val userId: String,
    val villaId: String,
    val expenseId: String,
    val receipt: DraftReceipt
)

private const val UPLOAD = "upload"
private const val TAG_PREFIX = "upload:"
private const val RETRY_SECONDS = 30L
private const val MAX_REFUSALS = 8

class WorkManagerReceiptQueue @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val files: LocalReceiptFiles,
    private val auth: Auth
) : ReceiptQueue {
    private val work get() = WorkManager.getInstance(context)

    override fun add(villaId: String, expenseId: String, receipts: List<DraftReceipt>) {
        val userId = auth.currentUserOrNull()?.id ?: return
        receipts.forEach { receipt ->
            // The file leaves the cache, which Android may empty, before anything is promised.
            val kept = files.draft(receipt).renameTo(files.upload(receipt))
            if (kept || files.upload(receipt).exists()) enqueue(Upload(userId, villaId, expenseId, receipt))
        }
    }

    override fun pending(expenseId: String): Flow<List<PendingReceipt>> =
        work.getWorkInfosByTagFlow(expenseId).map { infos ->
            infos.filter {
                it.state != WorkInfo.State.SUCCEEDED && it.state != WorkInfo.State.CANCELLED
            }.map {
                PendingReceipt(
                    it.upload().receipt,
                    when (it.state) {
                        WorkInfo.State.RUNNING -> UploadState.SENDING
                        WorkInfo.State.FAILED -> UploadState.FAILED
                        else -> UploadState.WAITING
                    }
                )
            }
        }

    override fun retry(expenseId: String) {
        val infos = work.getWorkInfosByTag(expenseId)
        infos.addListener(
            { infos.get().filter { it.state == WorkInfo.State.FAILED }.forEach { enqueue(it.upload()) } },
            Runnable::run
        )
    }

    private fun WorkInfo.upload() =
        Json.decodeFromString<Upload>(tags.first { it.startsWith(TAG_PREFIX) }.removePrefix(TAG_PREFIX))

    private fun enqueue(upload: Upload) {
        val json = Json.encodeToString(upload)
        val request =
            OneTimeWorkRequestBuilder<ReceiptUploadWorker>()
                .setInputData(workDataOf(UPLOAD to json))
                .addTag(upload.expenseId)
                .addTag(TAG_PREFIX + json)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_SECONDS, TimeUnit.SECONDS)
                .build()
        work.enqueueUniqueWork(upload.receipt.id, ExistingWorkPolicy.KEEP, request)
    }
}

class ReceiptUploadWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun auth(): Auth

        fun files(): LocalReceiptFiles

        fun storage(): ReceiptStorage
    }

    override suspend fun doWork(): Result {
        val needs = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        val upload = Json.decodeFromString<Upload>(inputData.getString(UPLOAD)!!)
        val file = needs.files().upload(upload.receipt)
        if (!file.exists()) return Result.failure()

        needs.auth().awaitInitialization()
        // Signed out, or someone else on this phone: the receipt waits for the person who added it.
        if (needs.auth().currentUserOrNull()?.id != upload.userId) return Result.retry()

        return try {
            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
            needs.storage().upload(upload.villaId, upload.expenseId, upload.receipt, bytes)
            file.delete()
            Result.success()
        } catch (e: AppException) {
            if (e.error == AppError.NETWORK ||
                runAttemptCount < MAX_REFUSALS
            ) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}
