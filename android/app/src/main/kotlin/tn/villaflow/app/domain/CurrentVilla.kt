package tn.villaflow.app.domain

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The only source of the screens, with or without network. */
@Singleton
class CurrentVilla @Inject constructor(
    private val session: SessionStore,
    private val store: VillaStore,
    scope: CoroutineScope
) {
    /** Null until the villa has been read once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val data: StateFlow<VillaData?> =
        session.state
            .map { state -> (state as? SessionState.Ready)?.let { it.villa.id to it.me.userId } }
            .distinctUntilChanged()
            .flatMapLatest { ids -> ids?.let { (villa, me) -> store.data(villa, me) } ?: flowOf(null) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** What the phone holds at this instant: [data] follows a moment later. */
    suspend fun now(): VillaData? {
        val ready = session.state.value as? SessionState.Ready ?: return null
        return store.data(ready.villa.id, ready.me.userId).first()
    }
}
