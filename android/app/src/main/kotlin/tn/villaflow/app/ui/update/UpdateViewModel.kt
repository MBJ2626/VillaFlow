package tn.villaflow.app.ui.update

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import tn.villaflow.app.domain.Updates

@HiltViewModel
class UpdateViewModel @Inject constructor(private val updates: Updates) : ViewModel() {
    val state = updates.state
    val shown = updates.shown

    fun check(now: Boolean = false) = updates.check(now)

    fun open() = updates.open()

    fun later() = updates.later()

    fun start() = updates.start()
}
