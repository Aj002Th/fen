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

class FenRepository(
    private val db: FenDb,
    private val autoMap: AutoMapStore,
    private val onLocalChange: () -> Unit = {},
    loadOnCreate: Boolean = true,
) : LedgerReader, LedgerWriter {

    private val writeLock = Any()
    private val _snapshot = MutableStateFlow(Snapshot())
    private val _ready = MutableStateFlow(false)
    private val loaded = java.util.concurrent.CountDownLatch(1)
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    init {
        if (loadOnCreate) refresh()
    }

    override fun readSnapshot(): Snapshot {
        loaded.await(5, java.util.concurrent.TimeUnit.SECONDS)
        return snapshot.value
    }

    fun refresh() {
        synchronized(writeLock) {
            _snapshot.value = load()
            _ready.value = true
            loaded.countDown()
        }
    }

    private fun load(): Snapshot = Snapshot(
        categories = db.categories(),
        transactions = db.transactions(),
    )

    private fun afterWrite() {
        onLocalChange()
        refresh()
    }

    private fun afterWriteDelta(update: (Snapshot) -> Snapshot) {
        onLocalChange()
        if (!_ready.value) {
            refresh()
            return
        }
        _snapshot.value = update(_snapshot.value)
    }

    private fun List<Tx>.orderedTransactions(): List<Tx> = sortedByDescending { it.occurredAt }

    private fun List<Category>.orderedCategories(): List<Category> = sortedBy { it.sortOrder }

    fun addTransaction(
        type: TxType,
        amountMinor: Long,
        categoryId: String?,
        note: String,
        occurredAt: Long,
    ) {
        val tx = Tx(
            id = UUID.randomUUID().toString(),
            type = type,
            amount = amountMinor,
            categoryId = categoryId,
            note = note.trim(),
            occurredAt = occurredAt,
        )
        synchronized(writeLock) {
            db.insertTx(tx)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    transactions = (snapshot.transactions + tx).orderedTransactions(),
                )
            }
        }
    }

    fun updateTransaction(tx: Tx) {
        synchronized(writeLock) {
            db.updateTx(tx)
            afterWriteDelta { snapshot ->
                val exists = snapshot.transactions.any { it.id == tx.id }
                snapshot.copy(
                    transactions = (
                        if (exists) snapshot.transactions.map { if (it.id == tx.id) tx else it }
                        else snapshot.transactions + tx
                    ).orderedTransactions(),
                )
            }
        }
    }

    fun deleteTransaction(id: String) {
        synchronized(writeLock) {
            db.deleteTx(id)
            afterWriteDelta { snapshot ->
                snapshot.copy(transactions = snapshot.transactions.filterNot { it.id == id })
            }
        }
    }

    fun addCategory(name: String, type: TxType, icon: String, color: Long) {
        val category = Category(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            type = type,
            icon = icon,
            color = color,
            sortOrder = db.nextCategoryOrder(),
        )
        synchronized(writeLock) {
            db.insertCategory(category)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = (snapshot.categories + category).orderedCategories(),
                )
            }
        }
    }

    fun updateCategory(category: Category) {
        synchronized(writeLock) {
            db.updateCategory(category)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = snapshot.categories
                        .map { if (it.id == category.id) category else it }
                        .orderedCategories(),
                )
            }
        }
    }

    fun reorderCategories(type: TxType, orderedIds: List<String>) {
        synchronized(writeLock) {
            db.reorderCategories(type, orderedIds)
            val order = orderedIds.withIndex().associate { (index, id) -> id to index }
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = snapshot.categories
                        .map { category ->
                            if (category.type == type) {
                                category.copy(sortOrder = order[category.id] ?: category.sortOrder)
                            } else {
                                category
                            }
                        }
                        .orderedCategories(),
                )
            }
        }
    }

    fun deleteCategory(id: String) {
        synchronized(writeLock) {
            autoMap.deleteForCategory(id)
            db.deleteCategory(id)
            afterWriteDelta { snapshot ->
                snapshot.copy(categories = snapshot.categories.filterNot { it.id == id })
            }
        }
    }

    fun mergeCategory(fromId: String, intoId: String) {
        synchronized(writeLock) {
            db.reassignCategory(fromId, intoId)
            autoMap.updateCategory(fromId, intoId)
            db.deleteCategory(fromId)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = snapshot.categories.filterNot { it.id == fromId },
                    transactions = snapshot.transactions
                        .map { if (it.categoryId == fromId) it.copy(categoryId = intoId) else it }
                        .orderedTransactions(),
                )
            }
        }
    }

    fun deleteCategoryWithTransactions(id: String) {
        synchronized(writeLock) {
            autoMap.deleteForCategory(id)
            db.deleteCategoryWithTransactions(id)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = snapshot.categories.filterNot { it.id == id },
                    transactions = snapshot.transactions.filterNot { it.categoryId == id },
                )
            }
        }
    }

    fun nextCategoryOrder(): Int = db.nextCategoryOrder()

    fun applyImport(plan: ImportPlan, batch: ImportBatch) {
        if (plan.transactions.isEmpty()) return
        synchronized(writeLock) {
            db.insertImport(plan.newCategories, plan.transactions, batch)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = (snapshot.categories + plan.newCategories).orderedCategories(),
                    transactions = (snapshot.transactions + plan.transactions).orderedTransactions(),
                )
            }
        }
    }

    fun restoreBackup(backup: FenBackup) {
        synchronized(writeLock) {
            db.replaceAll(backup.categories, backup.transactions)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    categories = backup.categories.orderedCategories(),
                    transactions = backup.transactions.orderedTransactions(),
                )
            }
        }
    }

    fun hasImportHash(hash: String): Boolean = db.hasImportHash(hash)

    fun ensureUncategorized(type: TxType): String = synchronized(writeLock) {
        db.ensureUncategorized(type)
    }

    fun deleteImportBatch(id: String) {
        synchronized(writeLock) {
            db.deleteImportBatch(id)
            afterWriteDelta { snapshot ->
                snapshot.copy(
                    transactions = snapshot.transactions.filterNot { it.importBatch == id },
                )
            }
        }
    }

    fun importBatches(): List<ImportBatch> = db.importBatches()

    fun seedDemoData(count: Int = 400, daysBack: Int = 180) {
        synchronized(writeLock) {
            db.seedDemoData(count, daysBack)
            afterWrite()
        }
    }

    fun clearTransactions() {
        synchronized(writeLock) {
            db.clearTransactions()
            afterWriteDelta { snapshot ->
                snapshot.copy(transactions = emptyList())
            }
        }
    }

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

    fun syncSnapshot(): SyncPayload = db.syncSnapshot()

    fun applySync(
        payload: SyncPayload,
        merge: (SyncPayload) -> SyncPayload,
    ): SyncPayload {
        // 整表替换前在写锁内再合一次，避免同步期间刚记的一笔被抹掉。
        val merged = synchronized(writeLock) {
            val result = merge(db.syncSnapshot())
            db.applySync(result)
            result
        }
        refresh()
        return merged
    }

    fun replaceSync(payload: SyncPayload) {
        synchronized(writeLock) {
            db.applySync(payload)
        }
        refresh()
    }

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
