package tn.villaflow.app.data.receipts

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.OperationType

class UploadTest {
    @Test
    fun `a receipt still waiting since the previous version of the app goes to its expense`() {
        val stored =
            """{"userId":"u","villaId":"v","expenseId":"e",
                "receipt":{"id":"r","fileName":"recu.jpg","mimeType":"image/jpeg"}}"""
        assertEquals(
            Upload("u", "v", "e", DraftReceipt("r", "recu.jpg", "image/jpeg"), OperationType.EXPENSE),
            Json.decodeFromString<Upload>(stored)
        )
    }
}
