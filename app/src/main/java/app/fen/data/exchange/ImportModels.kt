package app.fen.data.exchange

import app.fen.data.Category
import app.fen.data.FenBackup
import app.fen.data.Tx
import app.fen.data.TxType

data class Table(val rows: List<List<String>>)

data class SkippedRow(val line: Int, val reason: String, val raw: String)

data class ParsedRecord(
    val occurredAt: Long,
    val type: TxType,
    val amount: Long,
    val sourceCategory: String,
    val note: String,
    val isTransfer: Boolean = false,
    val suspectDuplicate: Boolean = false,
    val rawCategory: String = "",
)

data class SourceCategory(
    val name: String,
    val type: TxType,
    val count: Int,
    val amount: Long,
    val origins: List<String> = emptyList(),
)

data class SheetResult(
    val records: List<ParsedRecord>,
    val skipped: List<SkippedRow>,
    val warnings: List<String> = emptyList(),
    val source: String = "table",
)

enum class MappingKind { EXISTING, NEW, UNCATEGORIZED }

data class MappingTarget(
    val kind: MappingKind,
    val categoryId: String? = null,
    val newName: String = "",
)

data class CategoryMapping(
    val source: String,
    val type: TxType,
    val count: Int,
    val amount: Long,
    val target: MappingTarget,
    val origins: List<String> = emptyList(),
)

enum class TransferPolicy { SIGN, SKIP, EXPENSE, INCOME }

data class ImportPlan(
    val newCategories: List<Category>,
    val transactions: List<Tx>,
    val skippedTransfers: Int,
    val uncategorized: Int,
    val skippedDuplicates: Int,
)

data class ImportOutcome(
    val batchId: String?,
    val imported: Int,
    val newCategories: Int,
    val skipped: Int,
    val skippedDuplicates: Int,
)

const val UNCATEGORIZED_NAME = "未分类"

const val UNBUCKETED_NAME = "未归类"

fun sourceLabel(name: String): String = name.trim().ifEmpty { UNCATEGORIZED_NAME }

data class ImportSession(
    val fileName: String,
    val source: String,
    val backup: FenBackup?,
    val records: List<ParsedRecord>,
    val skipped: List<SkippedRow>,
    val warnings: List<String>,
    val mappings: List<CategoryMapping>,
) {
    val isBackup: Boolean get() = backup != null
    val expenseRecords: List<ParsedRecord> get() = records.filter { it.type == TxType.EXPENSE }
    val incomeRecords: List<ParsedRecord> get() = records.filter { it.type == TxType.INCOME }
    val transferCount: Int get() = records.count { it.isTransfer }
    val duplicateCount: Int get() = records.count { it.suspectDuplicate }
    val dateRange: Pair<Long, Long>? get() =
        if (records.isEmpty()) null else records.minOf { it.occurredAt } to records.maxOf { it.occurredAt }
    val total: Pair<Long, Long> get() =
        expenseRecords.sumOf { it.amount } to incomeRecords.sumOf { it.amount }

    fun mappingFor(source: String, type: TxType): CategoryMapping? =
        mappings.firstOrNull { it.source == sourceLabel(source) && it.type == type }
}

fun aggregateSourceCategories(records: List<ParsedRecord>): List<SourceCategory> =
    records.groupBy { sourceLabel(it.sourceCategory) to it.type }
        .map { (key, items) ->
            val origins = items
                .map { it.rawCategory.trim() }
                .filter { it.isNotEmpty() && it != key.first }
                .distinct()
            SourceCategory(
                name = key.first,
                type = key.second,
                count = items.size,
                amount = items.sumOf { it.amount },
                origins = origins,
            )
        }
        .sortedWith(compareBy<SourceCategory>({ it.type }, { -it.count }))
