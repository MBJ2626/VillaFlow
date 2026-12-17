package tn.villaflow.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AppInstaller

private const val RESULT = "tn.villaflow.app.INSTALL_RESULT"

/** Android checks the signature: a file signed with another key is refused, whoever published it. */
class AndroidInstaller @Inject constructor(@ApplicationContext private val context: Context) : AppInstaller {
    private val installer get() = context.packageManager.packageInstaller

    override val isAllowed: Boolean get() = context.packageManager.canRequestPackageInstalls()

    override suspend fun install(file: File) {
        val answer = CompletableDeferred<Int>()
        val receiver = ResultReceiver(answer)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        var sessionId: Int? = null
        try {
            withContext(Dispatchers.IO) {
                val id = installer.createSession(parameters(file))
                sessionId = id
                installer.openSession(id).use { session ->
                    session.openWrite(file.name, 0, file.length()).use { output ->
                        file.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    session.commit(resultSender(id))
                }
            }
            failure(answer.await())?.let { throw AppException(it) }
        } catch (e: IOException) {
            throw AppException(AppError.UPDATE_NO_SPACE, e)
        } finally {
            context.unregisterReceiver(receiver)
            sessionId?.let(::abandon)
        }
    }

    private fun parameters(file: File) = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        setSize(file.length())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
    }

    /** Mutable: Android adds its answer to it. Explicit, so that no other app receives it. */
    private fun resultSender(id: Int) = PendingIntent.getBroadcast(
        context,
        id,
        Intent(RESULT).setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
    ).intentSender

    private fun abandon(id: Int) {
        try {
            installer.abandonSession(id)
        } catch (_: SecurityException) {
            // Already finished: Android has forgotten it.
            return
        }
    }

    /** Null when the person said no. */
    private fun failure(status: Int): AppError? = when (status) {
        PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> null
        PackageInstaller.STATUS_FAILURE_STORAGE -> AppError.UPDATE_NO_SPACE
        else -> AppError.UPDATE_REFUSED
    }
}

private class ResultReceiver(private val answer: CompletableDeferred<Int>) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // The question of Android. The answer comes here too.
            val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (question != null) context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            answer.complete(status)
        }
    }
}
