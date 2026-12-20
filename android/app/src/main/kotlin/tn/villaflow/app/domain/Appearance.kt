package tn.villaflow.app.domain

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light, dark, or as the phone is set. Chosen in the settings, for this phone only. */
enum class ThemeChoice {
    LIGHT,
    DARK,
    SYSTEM;

    fun isDark(phoneIsDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> phoneIsDark
    }
}

/** Where the choice is kept. Automatic until the person chooses. */
interface ThemeChoices {
    fun saved(): ThemeChoice

    fun save(choice: ThemeChoice)
}

/** The look of the app on this phone, whoever is signed in: it stays the same after signing out. */
@Singleton
class Appearance @Inject constructor(private val choices: ThemeChoices) {
    private val mutableChoice = MutableStateFlow(choices.saved())
    val choice: StateFlow<ThemeChoice> = mutableChoice.asStateFlow()

    fun choose(choice: ThemeChoice) {
        choices.save(choice)
        mutableChoice.value = choice
    }
}
