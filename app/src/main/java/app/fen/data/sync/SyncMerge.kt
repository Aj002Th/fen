package app.fen.data.sync

/** 这次上传会让账少掉一大截，需要先问用户。 */
data class ShrinkFinding(
    val blocked: Boolean,
    val removedTransactions: Int,
    val removedCategories: Int,
)

data class MergeOutcome(
    val payload: SyncPayload,
    val shrink: ShrinkFinding,
)

/**
 * 按 id 合并两份完整快照。
 *
 * 每条记录、每条墓碑都是一个候选，谁的操作时间更晚谁赢；
 * 时间相同比设备 id，再相同比内容，保证两台手机算出同一个结果。
 * 删除也是一次操作：删除更晚，记录消失；修改更晚，记录回来。
 */
object SyncMerge {

    const val MIN_REMOVED = 20

    /** 墓碑保留 180 天；超过后不再参与合并和上传。 */
    const val TOMBSTONE_RETENTION_MS = 180L * 24 * 60 * 60 * 1000

    private const val TOMBSTONE_CONTENT = "\u0000tombstone"

    fun merge(
        local: SyncPayload,
        remote: SyncPayload,
        now: Long,
        countTombstones: Boolean = false,
        tombstoneCutoff: Long = 0L,
    ): MergeOutcome {
        val localTombs = local.tombstones
            .filter { tombstoneCutoff <= 0L || it.deletedAt >= tombstoneCutoff }
            .groupBy { it.entity }
        val remoteTombs = remote.tombstones
            .filter { tombstoneCutoff <= 0L || it.deletedAt >= tombstoneCutoff }
            .groupBy { it.entity }

        val (categories, categoryTombs) = resolve(
            localRecords = local.categories,
            remoteRecords = remote.categories,
            localTombs = localTombs[SyncEntityType.CATEGORY].orEmpty(),
            remoteTombs = remoteTombs[SyncEntityType.CATEGORY].orEmpty(),
            idOf = { it.id },
            updatedAt = { it.updatedAt },
            updatedBy = { it.updatedBy },
            content = { categoryContent(it) },
        )
        val (transactions, transactionTombs) = resolve(
            localRecords = local.transactions,
            remoteRecords = remote.transactions,
            localTombs = localTombs[SyncEntityType.TRANSACTION].orEmpty(),
            remoteTombs = remoteTombs[SyncEntityType.TRANSACTION].orEmpty(),
            idOf = { it.id },
            updatedAt = { it.updatedAt },
            updatedBy = { it.updatedBy },
            content = { transactionContent(it) },
        )
        val (batches, batchTombs) = resolve(
            localRecords = local.importBatches,
            remoteRecords = remote.importBatches,
            localTombs = localTombs[SyncEntityType.IMPORT_BATCH].orEmpty(),
            remoteTombs = remoteTombs[SyncEntityType.IMPORT_BATCH].orEmpty(),
            idOf = { it.id },
            updatedAt = { it.updatedAt },
            updatedBy = { it.updatedBy },
            content = { batchContent(it) },
        )

        val merged = SyncPayload(
            schemaVersion = SyncPayload().schemaVersion,
            syncedAt = now,
            categories = categories.sortedBy { it.id },
            transactions = transactions.sortedBy { it.id },
            importBatches = batches.sortedBy { it.id },
            settings = mergeSettings(local.settings, remote.settings),
            tombstones = (categoryTombs + transactionTombs + batchTombs)
                .sortedWith(compareBy({ it.entity.name }, { it.id })),
        )
        return MergeOutcome(merged, shrink(merged, remote, countTombstones))
    }

    /**
     * 判断准备上传的这份快照相对云端（或基准）是否少得可疑。
     *
     * 有墓碑的删除是用户做的，不算「说不清」；但合并后一条流水都不剩、
     * 云端还有，仍然要问，避免误点清空把云端也清掉。
     */
    fun shrink(
        uploaded: SyncPayload,
        reference: SyncPayload,
        countTombstones: Boolean = false,
    ): ShrinkFinding {
        val uploadedTx = uploaded.transactions.mapTo(HashSet()) { it.id }
        val uploadedTxTombs = uploaded.tombstones
            .filter { it.entity == SyncEntityType.TRANSACTION }
            .mapTo(HashSet()) { it.id }
        val removedTx = reference.transactions.count { it.id !in uploadedTx }
        val unexplainedTx = reference.transactions.count {
            it.id !in uploadedTx && (countTombstones || it.id !in uploadedTxTombs)
        }
        val maxTx = maxOf(uploaded.transactions.size, reference.transactions.size)
        val minTx = if (countTombstones) 1 else MIN_REMOVED
        val txBlocked = (uploaded.transactions.isEmpty() && reference.transactions.isNotEmpty()) ||
            (unexplainedTx >= minTx && (countTombstones || unexplainedTx * 2 >= maxTx))

        val uploadedCategories = uploaded.categories.mapTo(HashSet()) { it.id }
        val uploadedCategoryTombs = uploaded.tombstones
            .filter { it.entity == SyncEntityType.CATEGORY }
            .mapTo(HashSet()) { it.id }
        val removedCategories = reference.categories.count { it.id !in uploadedCategories }
        val unexplainedCategories = reference.categories.count {
            it.id !in uploadedCategories && (countTombstones || it.id !in uploadedCategoryTombs)
        }
        val maxCategories = maxOf(uploaded.categories.size, reference.categories.size)
        val minCategories = if (countTombstones) 1 else MIN_REMOVED
        val categoryBlocked =
            (uploaded.categories.isEmpty() && reference.categories.isNotEmpty()) ||
                (unexplainedCategories >= minCategories &&
                    (countTombstones || unexplainedCategories * 2 >= maxCategories))

        return ShrinkFinding(
            blocked = txBlocked || categoryBlocked,
            removedTransactions = removedTx,
            removedCategories = removedCategories,
        )
    }

    private data class Choice<T>(
        val record: T?,
        val tombstone: SyncTombstone?,
        val time: Long,
        val device: String,
        val content: String,
    )

    private fun <T> resolve(
        localRecords: List<T>,
        remoteRecords: List<T>,
        localTombs: List<SyncTombstone>,
        remoteTombs: List<SyncTombstone>,
        idOf: (T) -> String,
        updatedAt: (T) -> Long,
        updatedBy: (T) -> String,
        content: (T) -> String,
    ): Pair<List<T>, List<SyncTombstone>> {
        val localById = localRecords.associateBy(idOf)
        val remoteById = remoteRecords.associateBy(idOf)
        val localTombById = localTombs.associateBy { it.id }
        val remoteTombById = remoteTombs.associateBy { it.id }

        val ids = LinkedHashSet<String>()
        ids.addAll(localById.keys)
        ids.addAll(remoteById.keys)
        ids.addAll(localTombById.keys)
        ids.addAll(remoteTombById.keys)

        val records = mutableListOf<T>()
        val tombstones = mutableListOf<SyncTombstone>()

        for (id in ids) {
            val candidates = mutableListOf<Choice<T>>()
            localById[id]?.let {
                candidates.add(Choice(it, null, updatedAt(it), updatedBy(it), content(it)))
            }
            remoteById[id]?.let {
                candidates.add(Choice(it, null, updatedAt(it), updatedBy(it), content(it)))
            }
            localTombById[id]?.let {
                candidates.add(Choice(null, it, it.deletedAt, it.deletedBy, TOMBSTONE_CONTENT))
            }
            remoteTombById[id]?.let {
                candidates.add(Choice(null, it, it.deletedAt, it.deletedBy, TOMBSTONE_CONTENT))
            }
            if (candidates.isEmpty()) continue
            val winner = candidates.reduce { best, next -> if (beats(next, best)) next else best }
            val record = winner.record
            if (record != null) records.add(record) else tombstones.add(winner.tombstone!!)
        }

        return records to tombstones
    }

    private fun <T> beats(a: Choice<T>, b: Choice<T>): Boolean {
        if (a.time != b.time) return a.time > b.time
        if (a.device != b.device) return a.device > b.device
        return a.content >= b.content
    }

    private fun mergeSettings(
        local: List<SyncedSetting>,
        remote: List<SyncedSetting>,
    ): List<SyncedSetting> {
        val localByKey = local.associateBy { it.key }
        val remoteByKey = remote.associateBy { it.key }
        val keys = (localByKey.keys + remoteByKey.keys).toSortedSet()
        return keys.mapNotNull { key ->
            val mine = localByKey[key]
            val theirs = remoteByKey[key]
            when {
                mine == null -> theirs
                theirs == null -> mine
                // 两边都还没在打开同步之后改过：保留正在同步的这台手机的值，
                // 避免第一次对上时用另一台的主题盖掉正在看的这台。
                mine.updatedAt == 0L && theirs.updatedAt == 0L -> mine
                beatsSetting(theirs, mine) -> theirs
                else -> mine
            }
        }
    }

    private fun beatsSetting(a: SyncedSetting, b: SyncedSetting): Boolean {
        if (a.updatedAt != b.updatedAt) return a.updatedAt > b.updatedAt
        if (a.updatedBy != b.updatedBy) return a.updatedBy > b.updatedBy
        return a.value >= b.value
    }

    private fun categoryContent(item: SyncedCategory): String = listOf(
        item.id,
        item.name,
        item.type,
        item.icon,
        item.color.toString(),
        item.sortOrder.toString(),
    ).joinToString("\u0000")

    private fun transactionContent(item: SyncedTx): String = listOf(
        item.id,
        item.type,
        item.amount.toString(),
        item.categoryId ?: "",
        item.note,
        item.occurredAt.toString(),
        item.importBatch ?: "",
    ).joinToString("\u0000")

    private fun batchContent(item: SyncedImportBatch): String = listOf(
        item.id,
        item.source,
        item.label,
        item.createdAt.toString(),
        item.rows.toString(),
        item.fileHash ?: "",
    ).joinToString("\u0000")
}
