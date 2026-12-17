package tn.villaflow.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import tn.villaflow.app.data.receipts.LocalReceiptFiles
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.PushRegistration
import tn.villaflow.app.export.ReportFiles
import tn.villaflow.app.push.createNotificationChannel

@HiltAndroidApp
class VillaFlowApp : Application() {
    @Inject lateinit var auth: AuthRepository

    @Inject lateinit var receipts: LocalReceiptFiles

    @Inject lateinit var scope: CoroutineScope

    @Inject lateinit var exports: ReportFiles

    @Inject lateinit var push: PushRegistration

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel(this)
        scope.launch { push.run() }
        scope.launch(Dispatchers.IO) {
            auth.signedIn.filter { it == false }.collect {
                receipts.clearCache()
                exports.clear()
            }
        }
    }
}
