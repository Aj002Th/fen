package app.fen.data.sync

enum class SyncEntityType {
    CATEGORY,
    TRANSACTION,
    IMPORT_BATCH,
}

data class SyncTombstone(
    val entity: SyncEntityType,
    val id: String,
    val deletedAt: Long,
    val deletedBy: String,
)

data class SyncedCategory(
    val id: String,
    val name: String,
    val type: String,
    val icon: String,
    val color: Long,
    val sortOrder: Int,
    val updatedAt: Long,
    val updatedBy: String,
)

data class SyncedTx(
    val id: String,
    val type: String,
    val amount: Long,
    val categoryId: String?,
    val note: String,
    val occurredAt: Long,
    val importBatch: String?,
    val updatedAt: Long,
    val updatedBy: String,
)

data class SyncedImportBatch(
    val id: String,
    val source: String,
    val label: String,
    val createdAt: Long,
    val rows: Int,
    val fileHash: String?,
    val updatedAt: Long,
    val updatedBy: String,
)

data class SyncedSetting(
    val key: String,
    val value: String,
    val updatedAt: Long,
    val updatedBy: String,
)

data class SyncPayload(
    val schemaVersion: Int = 1,
    val syncedAt: Long = 0L,
    val categories: List<SyncedCategory> = emptyList(),
    val transactions: List<SyncedTx> = emptyList(),
    val importBatches: List<SyncedImportBatch> = emptyList(),
    val settings: List<SyncedSetting> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
) {
    fun isEmpty(): Boolean = categories.isEmpty() &&
        transactions.isEmpty() &&
        importBatches.isEmpty() &&
        settings.isEmpty()
}
