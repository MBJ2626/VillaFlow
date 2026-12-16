package tn.villaflow.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException

data class SubmitState(val busy: Boolean = false, val error: AppError? = null, val done: Boolean = false)

/** A screen that sends one thing at a time: a second tap while busy is ignored. */
abstract class SubmitViewModel : ViewModel() {
    private val mutableSubmit = MutableStateFlow(SubmitState())
    val submit: StateFlow<SubmitState> = mutableSubmit.asStateFlow()

    protected fun reset() {
        mutableSubmit.value = SubmitState()
    }

    protected fun reject(error: AppError) {
        mutableSubmit.value = SubmitState(error = error)
    }

    protected fun send(block: suspend () -> Unit) {
        if (mutableSubmit.value.busy) return
        mutableSubmit.value = SubmitState(busy = true)
        viewModelScope.launch {
            mutableSubmit.value =
                try {
                    block()
                    SubmitState(done = true)
                } catch (e: AppException) {
                    SubmitState(error = e.error)
                }
        }
    }
}
