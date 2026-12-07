package app.fen.data

import app.fen.autobook.classify.AutoMapStore
import app.fen.data.exchange.ImportPlan
import app.fen.data.ledger.AddCommit
import app.fen.data.ledger.AddCategoryCommit
import app.fen.data.ledger.BatchSummary
import app.fen.data.ledger.CommitResult
import app.fen.data.ledger.DeleteCommit
import app.fen.data.ledger.IdempotencyRecord
import app.fen.data.ledger.LedgerReader
import app.fen.data.ledger.LedgerWriter
import app.fen.data.ledger.UndoResult
import app.fen.data.ledger.UpdateBatchCommit
import app.fen.data.ledger.UpdateCategoriesCommit
import app.fen.data.ledger.UpdateCategoryEntry
import app.fen.data.ledger.UpdateCommit
import app.fen.data.ledger.UpdateEntry
import app.fen.data.ledger.WriteFailure
import app.fen.data.ledger.categoryFromLedgerJson
import app.fen.data.ledger.toLedgerJson
import app.fen.data.ledger.txFromLedgerJson
import app.fen.data.sync.SyncPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 目前数据量很小，整库加载进内存 + 写后刷新即可。
 * 等账单量级上来后再换成增量查询。
 *
 * MCP 的写入、撤销前像和幂等结果都在 fen.db 的同一个事务里提交，
 * 由 [writeLock] 和 UI 写入串行化。
 *
 * 所有本机写入与「应用同步结果」共用这把锁；同步落库时会整表替换，
 * 用户在合并期间刚记的一笔不能被抹掉。
 */
class FenRepository(
    private val db: FenDb,
    private val autoMap: AutoMapStore,
    private val onLocalChange: () -> Unit = {},
) : LedgerReader, LedgerWriter {

    private val writeLock = Any()
    private val _snapshot = MutableStateFlow(load())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    override fun readSnapshot(): Snapshot = snapshot.value

    fun refresh() {
        _snapshot.value = load()
    }

    private fun load(): Snapshot = Snapshot(
        categories = db.categories(),
        transactions = db.transactions(),
    )

    /** 本地写成功之后：通知同步有改动，再刷新界面状态。 */
    private fun afterWrite() {
        onLocalChange()
        refresh()
    }

    fun addTransaction(
        type: TxType,
        amountMinor: Long,
        categoryId: String?,
        note: String,
        occurredAt: Long,
    ) {
        synchronized(writeLock) {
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
            afterWrite()
        }
    }

    fun updateTransaction(tx: Tx) {
        synchronized(writeLock) {
            db.updateTx(tx)
            afterWrite()
        }
    }

    fun deleteTransaction(id: String) {
        synchronized(writeLock) {
            db.deleteTx(id)
            afterWrite()
        }
    }

    fun addCategory(name: String, type: TxType, icon: String, color: Long) {
        synchronized(writeLock) {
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
            afterWrite()
        }
    }

    fun updateCategory(category: Category) {
        synchronized(writeLock) {
            db.updateCategory(category)
            afterWrite()
        }
    }

    /** 记账页读的就是这个顺序，写完立刻生效。 */
    fun reorderCategories(type: TxType, orderedIds: List<String>) {
        synchronized(writeLock) {
            db.reorderCategories(type, orderedIds)
            afterWrite()
        }
    }

    fun deleteCategory(id: String) {
        synchronized(writeLock) {
            autoMap.deleteForCategory(id)
            db.deleteCategory(id)
            afterWrite()
        }
    }

    /** 转移流水并删除分类 */
    fun mergeCategory(fromId: String, intoId: String) {
        synchronized(writeLock) {
            db.reassignCategory(fromId, intoId)
            autoMap.updateCategory(fromId, intoId)
            db.deleteCategory(fromId)
            afterWrite()
        }
    }

    /** 删除分类以及它名下的所有流水 */
    fun deleteCategoryWithTransactions(id: String) {
        synchronized(writeLock) {
            autoMap.deleteForCategory(id)
            db.deleteCategoryWithTransactions(id)
            afterWrite()
        }
    }

    fun nextCategoryOrder(): Int = db.nextCategoryOrder()

    /** 写入一次导入（分类 + 流水 + 批次），单事务完成。 */
    fun applyImport(plan: ImportPlan, batch: ImportBatch) {
        if (plan.transactions.isEmpty()) return
        synchronized(writeLock) {
            db.insertImport(plan.newCategories, plan.transactions, batch)
            afterWrite()
        }
    }

    /** 恢复 Fen JSON 备份：整体替换（覆盖）现有分类与流水。 */
    fun restoreBackup(backup: FenBackup) {
        synchronized(writeLock) {
            db.replaceAll(backup.categories, backup.transactions)
            afterWrite()
        }
    }

    fun hasImportHash(hash: String): Boolean = db.hasImportHash(hash)

    fun ensureUncategorized(type: TxType): String = synchronized(writeLock) {
        db.ensureUncategorized(type)
    }

    /** 撤销一次导入：删除该批次写入的流水与批次记录（保留导入时新建的空分类）。 */
    fun deleteImportBatch(id: String) {
        synchronized(writeLock) {
            db.deleteImportBatch(id)
            afterWrite()
        }
    }

    fun importBatches(): List<ImportBatch> = db.importBatches()

    /** 开发/验收用：生成演示数据 */
    fun seedDemoData(count: Int = 400, daysBack: Int = 180) {
        synchronized(writeLock) {
            db.seedDemoData(count, daysBack)
            afterWrite()
        }
    }

    /** 开发/验收用：清空流水（保留分类） */
    fun clearTransactions() {
        synchronized(writeLock) {
            db.clearTransactions()
            afterWrite()
        }
    }

    // ---------- MCP 写入 ----------

    override fun idempotency(key: String): IdempotencyRecord? = db.idempotency(key)

    override fun commitAdd(commit: AddCommit): CommitResult = synchronized(writeLock) {
        replayOrNull(commit.meta.idempotencyKey, commit.meta.tool, commit.meta.argsHash)?.let { return it }

        val now = System.currentTimeMillis()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            validateCategories(commit.items)
            commit.items.forEach { db.insertTx(it) }
            db.insertMcpBatch(commit.meta, now)
            commit.items.forEach {
                db.insertMcpBatchItem(commit.meta.batchId, it.id, null, it.toLedgerJson())
            }
            db.insertIdempotency(commit.meta, now)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        afterWrite()
        CommitResult(commit.items.map { it.id })
    }

    override fun commitUpdate(commit: UpdateCommit): CommitResult =
        commitUpdates(
            UpdateBatchCommit(
                items = listOf(UpdateEntry(commit.before, commit.after)),
                meta = commit.meta,
            )
        )

    override fun commitUpdates(commit: UpdateBatchCommit): CommitResult = synchronized(writeLock) {
        replayOrNull(commit.meta.idempotencyKey, commit.meta.tool, commit.meta.argsHash)?.let { return it }

        val now = System.currentTimeMillis()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            commit.items.forEach { entry ->
                val current = db.txById(entry.before.id)
                    ?: throw WriteFailure.WriteConflict("Transaction no longer exists: ${entry.before.id}")
                if (current != entry.before) {
                    throw WriteFailure.WriteConflict("Transaction changed since it was read: ${entry.before.id}")
                }
            }
            validateCategories(commit.items.map { it.after })
            commit.items.forEach { entry ->
                db.updateTx(entry.after)
                db.insertMcpBatchItem(
                    commit.meta.batchId,
                    entry.after.id,
                    entry.before.toLedgerJson(),
                    entry.after.toLedgerJson(),
                )
            }
            db.insertMcpBatch(commit.meta, now)
            db.insertIdempotency(commit.meta, now)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        afterWrite()
        CommitResult(commit.items.map { it.after.id })
    }

    override fun commitDelete(commit: DeleteCommit): CommitResult = synchronized(writeLock) {
        replayOrNull(commit.meta.idempotencyKey, commit.meta.tool, commit.meta.argsHash)?.let { return it }

        val now = System.currentTimeMillis()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            commit.before.forEach { before ->
                val current = db.txById(before.id)
                    ?: throw WriteFailure.WriteConflict("Transaction no longer exists: ${before.id}")
                if (current != before) {
                    throw WriteFailure.WriteConflict("Transaction changed since it was read: ${before.id}")
                }
            }
            commit.before.forEach {
                db.deleteTx(it.id)
                db.insertMcpBatchItem(commit.meta.batchId, it.id, it.toLedgerJson(), null)
            }
            db.insertMcpBatch(commit.meta, now)
            db.insertIdempotency(commit.meta, now)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        afterWrite()
        CommitResult(commit.before.map { it.id })
    }

    override fun commitAddCategories(commit: AddCategoryCommit): CommitResult = synchronized(writeLock) {
        replayOrNull(commit.meta.idempotencyKey, commit.meta.tool, commit.meta.argsHash)?.let { return it }

        val now = System.currentTimeMillis()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            var order = db.nextCategoryOrder()
            val saved = commit.items.map { it.copy(sortOrder = order++) }
            saved.forEach { db.insertCategory(it) }
            db.insertMcpBatch(commit.meta, now)
            saved.forEach {
                db.insertMcpBatchItem(commit.meta.batchId, it.id, null, it.toLedgerJson())
            }
            db.insertIdempotency(commit.meta, now)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        afterWrite()
        CommitResult(commit.items.map { it.id })
    }

    override fun commitUpdateCategories(commit: UpdateCategoriesCommit): CommitResult = synchronized(writeLock) {
        replayOrNull(commit.meta.idempotencyKey, commit.meta.tool, commit.meta.argsHash)?.let { return it }

        val now = System.currentTimeMillis()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            commit.items.forEach { entry ->
                val current = db.categoryById(entry.before.id)
                    ?: throw WriteFailure.WriteConflict("Category no longer exists: ${entry.before.id}")
                if (current != entry.before) {
                    throw WriteFailure.WriteConflict("Category changed since it was read: ${entry.before.id}")
                }
            }
            commit.items.forEach { entry ->
                db.updateCategory(entry.after)
                db.insertMcpBatchItem(
                    commit.meta.batchId,
                    entry.after.id,
                    entry.before.toLedgerJson(),
                    entry.after.toLedgerJson(),
                )
            }
            db.insertMcpBatch(commit.meta, now)
            db.insertIdempotency(commit.meta, now)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        afterWrite()
        CommitResult(commit.items.map { it.after.id })
    }

    override fun undoBatch(batchId: String): UndoResult = synchronized(writeLock) {
        val now = System.currentTimeMillis()
        val batch = db.mcpBatch(batchId) ?: return UndoResult.NotFound(batchId)
        if (batch.undoneAt != null) return UndoResult.Conflict("Batch already undone")
        if (now - batch.createdAt > UNDO_WINDOW_MS) return UndoResult.Conflict("Undo window expired")

        val items = db.mcpBatchItems(batchId)
        val categoryBatch = batch.tool == ADD_CATEGORIES_TOOL || batch.tool == UPDATE_CATEGORIES_TOOL
        val database = db.writableDatabase
        var result: UndoResult = UndoResult.Ok(batchId)
        database.beginTransaction()
        try {
            items.forEach { item ->
                if (categoryBatch) {
                    val current = db.categoryById(item.txId)
                    val after = item.afterJson?.let { categoryFromLedgerJson(it) }
                    if (after != null && current != after) {
                        throw WriteFailure.WriteConflict("Category changed after the batch: ${item.txId}")
                    }
                    val before = item.beforeJson?.let { categoryFromLedgerJson(it) }
                    when {
                        before == null -> if (current != null) {
                            if (db.countTransactions(item.txId) > 0) {
                                throw WriteFailure.WriteConflict("Category is in use: ${item.txId}")
                            }
                            db.deleteCategory(item.txId)
                        }
                        current == null -> db.insertCategory(before)
                        else -> db.updateCategory(before)
                    }
                } else {
                    val current = db.txById(item.txId)
                    val after = item.afterJson?.let { txFromLedgerJson(it) }
                    if (after != null && current != after) {
                        throw WriteFailure.WriteConflict("Transaction changed after the batch: ${item.txId}")
                    }
                    val before = item.beforeJson?.let { txFromLedgerJson(it) }
                    when {
                        before == null -> db.deleteTx(item.txId)
                        current == null -> db.insertTx(before)
                        else -> db.updateTx(before)
                    }
                }
            }
            db.markBatchUndone(batchId, now)
            batch.idempotencyKey?.let { db.invalidateIdempotency(it, now) }
            database.setTransactionSuccessful()
        } catch (e: WriteFailure) {
            result = UndoResult.Conflict(e.message ?: "Undo conflict")
        } finally {
            database.endTransaction()
        }
        if (result is UndoResult.Ok) afterWrite()
        return result
    }

    override fun batch(batchId: String): BatchSummary? = db.mcpBatch(batchId)

    private fun replayOrNull(key: String, tool: String, argsHash: String): CommitResult? {
        val existing = db.idempotency(key) ?: return null
        if (existing.invalidatedAt != null) {
            throw WriteFailure.IdempotencyInvalidated("Request key was undone")
        }
        if (existing.tool != tool || existing.argsHash != argsHash) {
            throw WriteFailure.IdempotencyConflict("Request key reused with different arguments")
        }
        return CommitResult(emptyList(), replayed = true)
    }

    private fun validateCategories(items: List<Tx>) {
        if (items.none { it.categoryId != null }) return
        val categories = db.categories().associateBy { it.id }
        items.forEach { tx ->
            val categoryId = tx.categoryId ?: return@forEach
            val category = categories[categoryId]
                ?: throw WriteFailure.Validation("Category not found: $categoryId")
            if (category.type != tx.type) {
                throw WriteFailure.Validation("Category type does not match transaction type")
            }
        }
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

    fun pruneHistory(now: Long) = synchronized(writeLock) {
        db.pruneHistory(now)
    }

    private companion object {
        const val UNDO_WINDOW_MS = 24L * 60 * 60 * 1000
        const val ADD_CATEGORIES_TOOL = "add_categories"
        const val UPDATE_CATEGORIES_TOOL = "update_categories"
    }
}
