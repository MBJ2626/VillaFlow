package tn.villaflow.app.ui.settings

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import tn.villaflow.app.domain.Appearance
import tn.villaflow.app.domain.ThemeChoice

@HiltViewModel
class ThemeViewModel @Inject constructor(private val appearance: Appearance) : ViewModel() {
    val choice: StateFlow<ThemeChoice> = appearance.choice

    fun choose(choice: ThemeChoice) = appearance.choose(choice)
}
