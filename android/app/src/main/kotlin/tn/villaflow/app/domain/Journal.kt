package tn.villaflow.app.domain

import java.math.BigDecimal

/** A change and the operation it is about, as it is now. */
data class JournalEntry(val id: String, val change: Change, val operation: ListedOperation) {
    val amount: BigDecimal get() = change.amount ?: operation.amount
}

/** Latest first. There is no search by person: the journal says what happened, it does not watch anyone. */
fun VillaData.journal(action: ChangeAction?, query: String): List<JournalEntry> {
    val byId = operations().associateBy { it.id }
    val words = query.trim().searchable()
    return changes
        .filter { action == null || it.change.action == action }
        // The change may arrive one reading before its operation.
        .mapNotNull { logged ->
            byId[logged.operation.id]?.let { JournalEntry(logged.id, logged.change, it) }
        }
        .filter { entry ->
            words.isEmpty() || entry.operation.words.any { words in it.orEmpty().searchable() }
        }
        .sortedWith(compareBy<JournalEntry>({ it.change.at }, { it.id }).reversed())
}
