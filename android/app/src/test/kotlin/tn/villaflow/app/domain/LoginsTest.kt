package tn.villaflow.app.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class LoginsTest {
    @Test
    fun `a login becomes an account and back`() {
        assertEquals("karim@villaflow.test", accountEmail(" Karim "))
        assertEquals("karim", loginOf("karim@villaflow.test"))
    }

    @Test
    fun `a full address is kept`() {
        assertEquals("karim@exemple.tn", accountEmail("Karim@exemple.tn"))
        assertEquals("karim@exemple.tn", loginOf("karim@exemple.tn"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "ka rim", "@", "karim@", "karim@exemple", "é"])
    fun `refuses what cannot be a login`(typed: String) {
        assertNull(accountEmail(typed))
    }
}
