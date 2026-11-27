package app.fen.data

import app.fen.autobook.classify.AutoMapStore
import app.fen.data.exchange.ImportPlan
import app.fen.data.sync.SyncPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 目前数据量很小，整库加载进内存 + 写后刷新即可。
 * 等账单量级上来后再换成增量查询。
 *
 * 所有本机写入与「应用同步结果」共用一把锁：同步落库时会整表替换，
 * 用户在合并期间刚记的一笔不能被抹掉。
 */
class FenRepository(
    private val db: FenDb,
    private val autoMap: AutoMapStore,
    private val onLocalChange: () -> Unit = {},
) {

    private val writeLock = Any()

    private val _snapshot = MutableStateFlow(load())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private fun load(): Snapshot = Snapshot(
        categories = db.categories(),
        transactions = db.transactions(),
    )

    fun refresh() {
        _snapshot.value = load()
    }

    /** 本地写成功之后：通知同步有改动，再刷新界面状态。 */
    private fun afterWrite() {
        onLocalChange()
        refresh()
    }

    private fun <T> write(block: () -> T): T = synchronized(writeLock) {
        block().also { afterWrite() }
    }

    fun addTransaction(
        type: TxType,
        amountMinor: Long,
        categoryId: String?,
        note: String,
        occurredAt: Long,
    ) = write {
        db.insertTx(
            Tx(
                id = UUID.randomUUID().toString(),
                type = type,
                amount = amountMinor,
                categoryId = categoryId,
                note = note.trim(),
                occurredAt = occurredAt,
            )
        )
    }

    fun updateTransaction(tx: Tx) = write {
        db.updateTx(tx)
    }

    fun deleteTransaction(id: String) = write {
        db.deleteTx(id)
    }

    fun addCategory(name: String, type: TxType, icon: String, color: Long) = write {
        db.insertCategory(
            Category(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                type = type,
                icon = icon,
                color = color,
                sortOrder = db.nextCategoryOrder(),
            )
        )
    }

    fun updateCategory(category: Category) = write {
        db.updateCategory(category)
    }

    /** 记账页读的就是这个顺序，写完立刻生效。 */
    fun reorderCategories(type: TxType, orderedIds: List<String>) = write {
        db.reorderCategories(type, orderedIds)
    }

    fun deleteCategory(id: String) = write {
        autoMap.deleteForCategory(id)
        db.deleteCategory(id)
    }

    /** 转移流水并删除分类 */
    fun mergeCategory(fromId: String, intoId: String) = write {
        db.reassignCategory(fromId, intoId)
        autoMap.updateCategory(fromId, intoId)
        db.deleteCategory(fromId)
    }

    /** 删除分类以及它名下的所有流水 */
    fun deleteCategoryWithTransactions(id: String) = write {
        autoMap.deleteForCategory(id)
        db.deleteCategoryWithTransactions(id)
    }

    fun transactionCount(categoryId: String): Int = db.countTransactions(categoryId)

    fun nextCategoryOrder(): Int = db.nextCategoryOrder()

    /** 写入一次导入（分类 + 流水 + 批次），单事务完成。 */
    fun applyImport(plan: ImportPlan, batch: ImportBatch) {
        if (plan.transactions.isEmpty()) return
        write { db.insertImport(plan.newCategories, plan.transactions, batch) }
    }

    /** 恢复 Fen JSON 备份：整体替换（覆盖）现有分类与流水。 */
    fun restoreBackup(backup: FenBackup) = write {
        db.replaceAll(backup.categories, backup.transactions)
    }

    fun importBatches(): List<ImportBatch> = db.importBatches()

    fun hasImportHash(hash: String): Boolean = db.hasImportHash(hash)

    fun ensureUncategorized(type: TxType): String = synchronized(writeLock) {
        db.ensureUncategorized(type)
    }

    /** 撤销一次导入：删除该批次写入的流水与批次记录（保留导入时新建的空分类）。 */
    fun deleteImportBatch(id: String) = write {
        db.deleteImportBatch(id)
    }

    /* ------------------------------ 云端同步 ------------------------------ */

    fun syncSnapshot(): SyncPayload = db.syncSnapshot()

    /**
     * 应用合并结果。锁内重新读一次本机账本并交给 [merge] 再合一次，
     * 保证「合并期间用户刚记的那一笔」不会被整表替换抹掉。
     * 这不是本地新改动，不触发同步脏标记。
     */
    fun applySync(
        payload: SyncPayload,
        merge: (SyncPayload) -> SyncPayload,
    ): SyncPayload {
        val merged = synchronized(writeLock) {
            val result = merge(db.syncSnapshot())
            db.applySync(result)
            result
        }
        refresh()
        return merged
    }

    /** 精确替换，不再和本机内容合并。用户明确选择「改用云端」时用。 */
    fun replaceSync(payload: SyncPayload) {
        synchronized(writeLock) {
            db.applySync(payload)
        }
        refresh()
    }

    /** 打开同步时，给同步之前就存在的旧记录补上修改时间。 */
    fun stampLegacy(at: Long) = synchronized(writeLock) {
        db.stampLegacyRecords(at)
    }

    /** 开发/验收用：生成演示数据 */
    fun seedDemoData(count: Int = 400, daysBack: Int = 180) = write {
        db.seedDemoData(count, daysBack)
    }

    /** 开发/验收用：清空流水（保留分类） */
    fun clearTransactions() = write {
        db.clearTransactions()
    }
}
