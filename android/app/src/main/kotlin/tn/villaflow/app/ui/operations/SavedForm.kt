package tn.villaflow.app.ui.operations

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** What is typed in a form, kept when Android closes the app behind the camera. */
class SavedForm<F>(
    private val saved: SavedStateHandle,
    private val serializer: KSerializer<F>,
    blank: () -> F
) {
    private val restored = saved.get<String>(KEY)?.let { Json.decodeFromString(serializer, it) }
    private val mutableValue = MutableStateFlow(restored ?: blank())
    val value: StateFlow<F> = mutableValue.asStateFlow()
    val wasRestored: Boolean = restored != null

    fun update(change: F.() -> F) {
        mutableValue.update { it.change() }
        saved[KEY] = Json.encodeToString(serializer, mutableValue.value)
    }

    private companion object {
        const val KEY = "form"
    }
}
