package tn.villaflow.app.data

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PrepChangeAction

class ChangeRowTest {
    private fun row(type: String, action: String) = Json.decodeFromString<ChangeRow>(
        """{"id":"c1","entity_type":"$type","entity_id":"e1","action":"$action",""" +
            """"new_values":{"amount":"12.500"},"created_at":"2026-12-18T10:00:00Z",""" +
            """"profiles":{"full_name":"Karim"}}"""
    )

    @Test
    fun `reads a change of a known operation`() {
        val change = row("expense", "create").toDomain()!!

        assertEquals(OperationType.EXPENSE, change.operation.type)
        assertEquals(ChangeAction.CREATE, change.change.action)
    }

    @Test
    fun `leaves out what this version cannot show instead of stopping the reading`() {
        assertNull(row("stock_movement", "create").toDomain())
        assertNull(row("stock_item", "archive").toDomain())
    }

    @Test
    fun `a preparation is told only when it is ready or reopened`() {
        val ready = row("prep_session", "close").toPrepChange()!!
        assertEquals(PrepChangeAction.CLOSE, ready.action)
        assertEquals("e1", ready.sessionId)
        assertEquals("Karim", ready.author)
        assertEquals(PrepChangeAction.REOPEN, row("prep_session", "reopen").toPrepChange()?.action)

        assertNull(row("prep_session", "create").toPrepChange())
        assertNull(row("prep_session", "update").toPrepChange())
        assertNull(row("prep_task", "update").toPrepChange())
        assertNull(row("expense", "close").toPrepChange())
    }
}
