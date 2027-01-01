package tn.villaflow.app.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppearanceTest {
    private class SavedChoices : ThemeChoices {
        var kept: ThemeChoice? = null

        override fun saved() = kept ?: ThemeChoice.SYSTEM

        override fun save(choice: ThemeChoice) {
            kept = choice
        }
    }

    @Test
    fun `automatic follows the phone, light and dark do not`() {
        assertTrue(ThemeChoice.SYSTEM.isDark(phoneIsDark = true))
        assertFalse(ThemeChoice.SYSTEM.isDark(phoneIsDark = false))
        assertTrue(ThemeChoice.DARK.isDark(phoneIsDark = false))
        assertFalse(ThemeChoice.LIGHT.isDark(phoneIsDark = true))
    }

    @Test
    fun `automatic until the person chooses, then the choice comes back when the app opens again`() {
        val saved = SavedChoices()
        val appearance = Appearance(saved)
        assertEquals(ThemeChoice.SYSTEM, appearance.choice.value)

        appearance.choose(ThemeChoice.DARK)
        assertEquals(ThemeChoice.DARK, appearance.choice.value)
        assertEquals(ThemeChoice.DARK, Appearance(saved).choice.value)
    }
}
