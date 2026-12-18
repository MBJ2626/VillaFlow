package tn.villaflow.app.domain

/** A change and the operation it is about, as it is now. */
data class JournalEntry(val id: String, val change: Change, val operation: ListedOperation) {
    val money: Money get() = Money.of(change.amount ?: operation.amount, operation.rate)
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

/** A stock line of the history, with what it is about as it is now. */
data class StockJournalEntry(val change: StockChange, val item: StockItem, val movement: StockMovement?) {
    /** How the history filters it: an undoing or an archive counts as a cancellation. */
    val action: ChangeAction
        get() = when {
            change.action == StockChangeAction.ARCHIVE -> ChangeAction.VOID
            movement?.reason == StockReason.REVERSAL -> ChangeAction.VOID
            change.action == StockChangeAction.UPDATE -> ChangeAction.UPDATE
            else -> ChangeAction.CREATE
        }
}

/** One line of the history: money or stock. */
sealed interface HistoryEntry {
    val id: String
    val at: java.time.Instant

    data class OfOperation(val entry: JournalEntry) : HistoryEntry {
        override val id get() = entry.id
        override val at get() = entry.change.at
    }

    data class OfStock(val entry: StockJournalEntry) : HistoryEntry {
        override val id get() = entry.change.id
        override val at get() = entry.change.at
    }
}

/** Money and stock together, latest first. No search by person, as for the journal. */
fun VillaData.history(action: ChangeAction?, query: String): List<HistoryEntry> {
    val words = query.trim().searchable()
    val stockEntries = stockChanges.mapNotNull { change ->
        val movement = change.movementId?.let(stock::movement)
        val item = stock.item(change.itemId ?: movement?.itemId ?: return@mapNotNull null)
            ?: return@mapNotNull null
        StockJournalEntry(change, item, movement)
    }.filter { entry ->
        (action == null || entry.action == action) &&
            (words.isEmpty() || words in entry.item.name.searchable())
    }
    return (
        journal(action, query).map { HistoryEntry.OfOperation(it) } +
            stockEntries.map { HistoryEntry.OfStock(it) }
        )
        .sortedWith(compareBy<HistoryEntry>({ it.at }, { it.id }).reversed())
}
