package app.fen.data.exchange

import app.fen.data.Category
import app.fen.data.Tx
import app.fen.data.TxType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object FenCsv {

    val header: List<String> = listOf("日期", "类型", "金额", "分类", "备注")

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)

    fun encode(
        categories: List<Category>,
        transactions: List<Tx>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val nameById = categories.associate { it.id to it.name }
        val rows = ArrayList<List<String>>(transactions.size + 1)
        rows.add(header)
        transactions.sortedBy { it.occurredAt }.forEach { tx ->
            rows.add(
                listOf(
                    Instant.ofEpochMilli(tx.occurredAt).atZone(zone).format(dateFormatter),
                    if (tx.type == TxType.EXPENSE) "支出" else "收入",
                    minorToPlainText(tx.amount),
                    tx.categoryId?.let { nameById[it] } ?: "",
                    tx.note,
                )
            )
        }
        return Csv.writeForExcel(rows)
    }
}
