package app.fen.data.sync

/** 同步文件里出现的实体种类。 */
enum class SyncEntityType {
    CATEGORY,
    TRANSACTION,
    IMPORT_BATCH,
}

/**
 * 删除不直接从快照里抹掉，而是留一条墓碑，告诉别的设备「这条是在这个时间被删的」。
 * 清早了，还没同步过的旧设备会把账复活。
 */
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

/**
 * 长期设置的一项。隐藏常用分类和降权按分类 id 各算一项，
 * 所以 A 隐藏餐饮、B 隐藏购物，两边都留得住。
 */
data class SyncedSetting(
    val key: String,
    val value: String,
    val updatedAt: Long,
    val updatedBy: String,
)

/**
 * 解密后的完整快照。不保留一条记录的历史版本：
 * 同一条改一百次，这里仍然只有一条。
 */
data class SyncPayload(
    val schemaVersion: Int = 1,
    val syncedAt: Long = 0L,
    val categories: List<SyncedCategory> = emptyList(),
    val transactions: List<SyncedTx> = emptyList(),
    val importBatches: List<SyncedImportBatch> = emptyList(),
    val settings: List<SyncedSetting> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
) {
    /** 只判断有没有实际账本内容；墓碑不算，清空后仍需要把它们传上去。 */
    fun isEmpty(): Boolean = categories.isEmpty() &&
        transactions.isEmpty() &&
        importBatches.isEmpty() &&
        settings.isEmpty()
}
