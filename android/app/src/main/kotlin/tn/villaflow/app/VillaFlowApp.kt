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

@HiltAndroidApp
class VillaFlowApp : Application() {
    @Inject lateinit var auth: AuthRepository

    @Inject lateinit var receipts: LocalReceiptFiles

    @Inject lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.IO) {
            auth.signedIn.filter { it == false }.collect { receipts.clearCache() }
        }
    }
}
