package tn.villaflow.app.ui.operations

import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** What is typed in a form, kept when Android closes the app behind the camera. */
class SavedForm<F>(
    private val saved: SavedStateHandle,
    private val serializer: KSerializer<F>,
    blank: () -> F
) {
    private val restored = saved.get<String>(KEY)?.let { Json.decodeFromString(serializer, it) }
    val wasRestored: Boolean = restored != null

    var value: F = restored ?: blank()
        set(next) {
            field = next
            saved[KEY] = Json.encodeToString(serializer, next)
        }

    private companion object {
        const val KEY = "form"
    }
}
