package tn.villaflow.app.domain

import java.time.Instant
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.notification

class NotificationsTest {
    @Test
    fun `each notification opens what it is about`() {
        val expense = OperationRef(OperationType.EXPENSE, "e")
        assertEquals(NotificationSubject.OfOperation(expense), notification("n").subject)
        assertEquals(
            NotificationSubject.OfCashbox,
            notification("n", NotificationType.CASH_LOW, operation = null).subject
        )
        // 9:00 in Tunis on January 1st: the report is that of December.
        assertEquals(
            NotificationSubject.OfMonth(YearMonth.of(2026, 12)),
            notification("n", NotificationType.MONTHLY_REPORT, null, "2027-01-01T08:00:00Z").subject
        )
        assertNull(notification("n", type = null, operation = null).subject)
        assertEquals(
            NotificationSubject.OfProduct("paper"),
            notification("n", NotificationType.STOCK_LOW, operation = null).copy(productId = "paper").subject
        )
        // The summary of a quick inventory names no product: it opens the stock.
        assertEquals(
            NotificationSubject.OfRestock,
            notification("n", NotificationType.STOCK_LOW, operation = null).subject
        )
    }

    @Test
    fun `an unknown type does not break an older app`() {
        assertEquals(NotificationType.CASH_LOW, NotificationType.of("cash_low"))
        assertNull(NotificationType.of("something_new"))
    }

    @Test
    fun `a comment is corrected by its author, for a quarter of an hour`() {
        val sent = Instant.parse("2026-12-16T09:00:00Z")
        val comment = Comment("c", "Merci", "owner", "Sami", sent)
        assertTrue(comment.canBeEditedBy("owner", sent.plusSeconds(899)))
        assertFalse(comment.canBeEditedBy("owner", sent.plusSeconds(900)))
        assertFalse(comment.canBeEditedBy("manager", sent))
        assertFalse(comment.canBeEditedBy(null, sent))
    }
}
