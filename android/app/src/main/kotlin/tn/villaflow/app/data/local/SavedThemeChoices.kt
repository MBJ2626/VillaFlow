package tn.villaflow.app.data.local

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import tn.villaflow.app.domain.ThemeChoice
import tn.villaflow.app.domain.ThemeChoices

class SavedThemeChoices @Inject constructor(@ApplicationContext context: Context) : ThemeChoices {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    override fun saved(): ThemeChoice =
        ThemeChoice.entries.firstOrNull { it.name == preferences.getString(KEY, null) } ?: ThemeChoice.SYSTEM

    override fun save(choice: ThemeChoice) = preferences.edit { putString(KEY, choice.name) }

    private companion object {
        const val KEY = "theme"
    }
}
