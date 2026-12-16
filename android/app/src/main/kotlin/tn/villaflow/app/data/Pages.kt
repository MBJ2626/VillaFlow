package tn.villaflow.app.data

private const val PAGE = 1000

/** The server never returns more than [PAGE] rows at once, and does not say that it stopped. */
internal suspend fun <T> readAll(read: suspend (LongRange) -> List<T>): List<T> {
    val rows = mutableListOf<T>()
    do {
        val page = read(rows.size.toLong() until rows.size.toLong() + PAGE)
        rows += page
    } while (page.size == PAGE)
    return rows
}
