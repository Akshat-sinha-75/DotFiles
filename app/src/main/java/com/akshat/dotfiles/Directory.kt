package com.akshat.dotfiles

data class Document(
    val id: String,
    val name: String,
    val type: String,
    val size: Long? = null,
    val modified: Long? = null,
    val flags: Int = 0,
) {
    val directory get() = type == "vnd.android.document/directory"
    val hidden get() = name.startsWith('.')
}

enum class Order(val label: String) { NAME("Name"), SIZE("Size"), DATE("Modified"), TYPE("Type") }

fun sortedDocuments(
    rows: List<Document>,
    showHidden: Boolean,
    order: Order,
    descending: Boolean,
): List<Document> {
    val byName = compareBy<Document, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
    // Keep unknown dates and sizes last in both directions.
    val numbers = nullsLast<Long>(if (descending) reverseOrder() else naturalOrder())
    val primary = when (order) {
        Order.NAME -> if (descending) byName.reversed() else byName
        Order.TYPE -> if (descending) compareByDescending<Document> { it.type } else compareBy { it.type }
        Order.SIZE -> compareBy(numbers) { row: Document -> row.size }
        Order.DATE -> compareBy(numbers) { row: Document -> row.modified }
    }
    return rows.filter { showHidden || !it.hidden }
        .sortedWith(compareByDescending<Document> { it.directory }.then(primary).then(byName).thenBy { it.id })
}

fun filterDocuments(sorted: List<Document>, query: String): List<Document> {
    val term = query.trim()
    return if (term.isEmpty()) sorted else sorted.filter { it.name.contains(term, ignoreCase = true) }
}

fun <T> recentFirst(previous: List<T>, item: T, identity: (T) -> String): List<T> =
    (listOf(item) + previous.filterNot { identity(it) == identity(item) }).take(12)
