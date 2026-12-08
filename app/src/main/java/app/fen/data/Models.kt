package app.fen.data

enum class TxType { EXPENSE, INCOME }

data class Category(
    val id: String,
    val name: String,
    val type: TxType,
    val icon: String,
    val color: Long,
    val sortOrder: Int,
)

data class Tx(
    val id: String,
    val type: TxType,
    val amount: Long,
    val categoryId: String?,
    val note: String,
    val occurredAt: Long,
    val importBatch: String? = null,
)

data class ImportBatch(
    val id: String,
    val source: String,
    val label: String,
    val createdAt: Long,
    val rows: Int,
    val remaining: Int = rows,
    val fileHash: String? = null,
)

data class Snapshot(
    val categories: List<Category> = emptyList(),
    val transactions: List<Tx> = emptyList(),
)
