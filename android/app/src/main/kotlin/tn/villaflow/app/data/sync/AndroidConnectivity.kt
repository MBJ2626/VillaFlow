package tn.villaflow.app.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import tn.villaflow.app.domain.Connectivity

@Singleton
class AndroidConnectivity @Inject constructor(@ApplicationContext context: Context) : Connectivity {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    override val online = MutableStateFlow(manager.activeNetwork != null)

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online.value = true
                }

                override fun onLost(network: Network) {
                    online.value = false
                }
            }
        )
    }
}
