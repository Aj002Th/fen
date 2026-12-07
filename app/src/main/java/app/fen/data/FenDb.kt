package app.fen.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.fen.data.exchange.UNCATEGORIZED_NAME
import app.fen.data.ledger.BatchItem
import app.fen.data.ledger.BatchMeta
import app.fen.data.ledger.BatchSummary
import app.fen.data.ledger.IdempotencyRecord
import app.fen.data.sync.SyncCodec
import app.fen.data.sync.SyncEntityType
import app.fen.data.sync.SyncPayload
import app.fen.data.sync.SyncTombstone
import app.fen.data.sync.SyncedCategory
import app.fen.data.sync.SyncedImportBatch
import app.fen.data.sync.SyncedTx
import java.util.UUID

/**
 * 极简本地存储：手写 SQLite，避免在 AGP 9 / Kotlin 2.4 上引入注解处理器。
 * 金额统一使用「分」为单位的 Long，避免浮点误差。
 */
class FenDb(
    context: Context,
    name: String = "fen.db",
    private val deviceId: String = "",
    private val clock: () -> Long = System::currentTimeMillis,
) : SQLiteOpenHelper(context, name, null, DB_VERSION) {

    private fun stamp(): SyncStamp = SyncStamp(clock(), deviceId)

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE category(
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                icon TEXT NOT NULL DEFAULT 'other',
                color INTEGER NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                updated_by TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE tx(
                id TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                amount INTEGER NOT NULL,
                category_id TEXT,
                note TEXT NOT NULL DEFAULT '',
                occurred_at INTEGER NOT NULL,
                import_batch TEXT,
                updated_at INTEGER NOT NULL DEFAULT 0,
                updated_by TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE import_batch(
                id TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                rows INTEGER NOT NULL,
                file_hash TEXT,
                updated_at INTEGER NOT NULL DEFAULT 0,
                updated_by TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE sync_tombstone(
                entity TEXT NOT NULL,
                id TEXT NOT NULL,
                deleted_at INTEGER NOT NULL,
                deleted_by TEXT NOT NULL,
                PRIMARY KEY(entity, id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_occurred ON tx(occurred_at)")
        db.execSQL("CREATE INDEX idx_tx_batch ON tx(import_batch)")
        db.execSQL(
            """
            CREATE TABLE auto_map(
                merchant_key TEXT NOT NULL,
                type TEXT NOT NULL,
                category_id TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(merchant_key, type)
            )
            """.trimIndent()
        )
        createMcpTables(db)
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            db.execSQL("DROP TABLE IF EXISTS tx")
            db.execSQL("DROP TABLE IF EXISTS category")
            db.execSQL("DROP TABLE IF EXISTS account")
            db.execSQL("DROP TABLE IF EXISTS budget")
            onCreate(db)
            return
        }
        if (oldVersion < 4) {
            db.execSQL("UPDATE tx SET category_id = NULL WHERE category_id IN (SELECT id FROM category WHERE name = '其他')")
            db.execSQL("DELETE FROM category WHERE name = '其他'")
        }
        if (oldVersion < 5) {
            // 拍平成单层：子分类的流水归到父分类，然后删掉子分类列
            db.execSQL(
                """
                UPDATE tx SET category_id = (
                    SELECT parent_id FROM category c WHERE c.id = tx.category_id
                ) WHERE category_id IN (SELECT id FROM category WHERE parent_id IS NOT NULL)
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE category_new(
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    type TEXT NOT NULL,
                    icon TEXT NOT NULL DEFAULT 'other',
                    color INTEGER NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO category_new(id, name, type, icon, color, sort_order)
                SELECT id, name, type, icon, color, sort_order FROM category WHERE parent_id IS NULL
                """.trimIndent()
            )
            db.execSQL("DROP TABLE category")
            db.execSQL("ALTER TABLE category_new RENAME TO category")
        }
        // master 把 v6/v7 的导入批次迁移合并成幂等检查
        ensureImportBatchSchema(db)
        // 合并前的开发版把 v10 用作了同步表，没有 master 的 auto_map；
        // 这里也做成幂等补齐，避免版本号撞车后图片导入缺表。
        ensureAutoMapSchema(db)
        createMcpTables(db)

        // 同步从 v12 开始（master 的 v10 是 auto_map，v11 是 MCP 表）。
        // 补列必须排在 v8/v9 之前，因为那两段会写 updated_at / updated_by。
        if (oldVersion < 12) {
            addColumnIfMissing(db, "category", "updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "category", "updated_by", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "tx", "updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "tx", "updated_by", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "import_batch", "updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "import_batch", "updated_by", "TEXT NOT NULL DEFAULT ''")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS sync_tombstone(
                    entity TEXT NOT NULL,
                    id TEXT NOT NULL,
                    deleted_at INTEGER NOT NULL,
                    deleted_by TEXT NOT NULL,
                    PRIMARY KEY(entity, id)
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 8) {
            // 「未分类」成为真实分类；NULL / 已删除分类的流水一并归进去
            for (type in TxType.entries) {
                val id = ensureUncategorized(db, type, SyncStamp(0L, ""))
                db.execSQL(
                    """
                    UPDATE tx SET category_id = ?
                    WHERE type = ? AND (category_id IS NULL OR category_id NOT IN (SELECT id FROM category))
                    """.trimIndent(),
                    arrayOf(id, type.name),
                )
            }
        }
        if (oldVersion < 9) {
            addBuiltinCategories(db)
        }
        if (oldVersion < 10) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS auto_map(
                    merchant_key TEXT NOT NULL,
                    type TEXT NOT NULL,
                    category_id TEXT NOT NULL,
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY(merchant_key, type)
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 12) {
            migrateBuiltinCategoryIds(db)
        }
        if (oldVersion < 13) {
            migrateCategoryIcons(db)
        }
    }

    private fun createMcpTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mcp_batch(
              id TEXT PRIMARY KEY,
              tool TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              undone_at INTEGER,
              client_name TEXT,
              args_summary TEXT,
              idempotency_key TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mcp_batch_item(
              batch_id TEXT NOT NULL,
              tx_id TEXT NOT NULL,
              before_json TEXT,
              after_json TEXT,
              PRIMARY KEY(batch_id, tx_id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mcp_idempotency(
              key TEXT PRIMARY KEY,
              tool TEXT NOT NULL,
              args_hash TEXT NOT NULL,
              response_json TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              invalidated_at INTEGER
            )
            """.trimIndent()
        )
    }

    private fun ensureImportBatchSchema(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS import_batch(
                id TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                rows INTEGER NOT NULL,
                file_hash TEXT
            )
            """.trimIndent()
        )
        addColumnIfMissing(db, "tx", "import_batch", "TEXT")
        addColumnIfMissing(db, "import_batch", "file_hash", "TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_batch ON tx(import_batch)")
    }

    private fun ensureAutoMapSchema(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS auto_map(
                merchant_key TEXT NOT NULL,
                type TEXT NOT NULL,
                category_id TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(merchant_key, type)
            )
            """.trimIndent()
        )
    }

    private fun addColumnIfMissing(
        db: SQLiteDatabase,
        table: String,
        column: String,
        type: String,
    ) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == column) {
                    found = true
                    break
                }
            }
            found
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $type")
    }

    /** 补上 v9 新增的转账 / 退款。缺哪个补哪个，已有的不改。 */
    private fun addBuiltinCategories(db: SQLiteDatabase) {
        val existing = db.query(
            "category",
            arrayOf("name", "type", "sort_order"),
            null, null, null, null, null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        CategorySlot(
                            name = cursor.getString(0),
                            type = TxType.valueOf(cursor.getString(1)),
                            sortOrder = cursor.getInt(2),
                        )
                    )
                }
            }
        }
        val plan = planV9(existing)
        plan.sortUpdates.forEach { update ->
            db.update(
                "category",
                ContentValues().apply { put("sort_order", update.sortOrder) },
                "name = ? AND type = ?",
                arrayOf(update.name, update.type.name),
            )
        }
        plan.inserts.forEach { (category, order) ->
            db.insertOrThrow(
                "category",
                null,
                Category(
                    id = category.id,
                    name = category.name,
                    type = category.type,
                    icon = category.icon,
                    color = category.color,
                    sortOrder = order,
                ).toValues(SyncStamp(0L, "")),
            )
        }
    }

    private fun seed(db: SQLiteDatabase) {
        var order = 0
        BuiltinCategories.all().forEach { category ->
            db.insert("category", null, ContentValues().apply {
                put("id", category.id)
                put("name", category.name)
                put("type", category.type.name)
                put("icon", category.icon)
                put("color", category.color)
                put("sort_order", order++)
            })
        }
    }

    fun categories(): List<Category> = readableDatabase.query(
        "category",
        arrayOf("id", "name", "type", "icon", "color", "sort_order"),
        null, null, null, null, "sort_order",
    ).use { c -> c.mapAll { it.toCategory() } }

    fun transactions(): List<Tx> = readableDatabase.query(
        "tx",
        arrayOf("id", "type", "amount", "category_id", "note", "occurred_at", "import_batch"),
        null, null, null, null, "occurred_at DESC",
    ).use { c -> c.mapAll { it.toTx() } }

    fun insertTx(tx: Tx) = insertTx(tx, stamp())

    fun insertTx(tx: Tx, stamp: SyncStamp) {
        writableDatabase.insertOrThrow("tx", null, tx.toValues(stamp))
    }

    fun updateTx(tx: Tx) = updateTx(tx, stamp())

    fun updateTx(tx: Tx, stamp: SyncStamp) {
        writableDatabase.update("tx", tx.toValues(stamp), "id = ?", arrayOf(tx.id))
    }

    fun deleteTx(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            putTombstone(db, SyncEntityType.TRANSACTION, id, stamp())
            db.delete("tx", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun txById(id: String): Tx? = readableDatabase.query(
        "tx",
        arrayOf("id", "type", "amount", "category_id", "note", "occurred_at", "import_batch"),
        "id = ?",
        arrayOf(id),
        null,
        null,
        null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toTx() else null }

    fun idempotency(key: String): IdempotencyRecord? = readableDatabase.query(
        "mcp_idempotency",
        arrayOf("key", "tool", "args_hash", "response_json", "created_at", "invalidated_at"),
        "key = ?",
        arrayOf(key),
        null,
        null,
        null,
    ).use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        IdempotencyRecord(
            key = cursor.getString(0),
            tool = cursor.getString(1),
            argsHash = cursor.getString(2),
            responseJson = cursor.getString(3),
            createdAt = cursor.getLong(4),
            invalidatedAt = if (cursor.isNull(5)) null else cursor.getLong(5),
        )
    }

    fun insertIdempotency(meta: BatchMeta, createdAt: Long) {
        writableDatabase.insertOrThrow(
            "mcp_idempotency",
            null,
            ContentValues().apply {
                put("key", meta.idempotencyKey)
                put("tool", meta.tool)
                put("args_hash", meta.argsHash)
                put("response_json", meta.responseJson)
                put("created_at", createdAt)
            },
        )
    }

    fun invalidateIdempotency(key: String, at: Long) {
        writableDatabase.update(
            "mcp_idempotency",
            ContentValues().apply { put("invalidated_at", at) },
            "key = ?",
            arrayOf(key),
        )
    }

    fun insertMcpBatch(meta: BatchMeta, createdAt: Long) {
        writableDatabase.insertOrThrow(
            "mcp_batch",
            null,
            ContentValues().apply {
                put("id", meta.batchId)
                put("tool", meta.tool)
                put("created_at", createdAt)
                put("client_name", meta.clientName)
                put("idempotency_key", meta.idempotencyKey)
            },
        )
    }

    fun insertMcpBatchItem(
        batchId: String,
        txId: String,
        beforeJson: String?,
        afterJson: String?,
    ) {
        writableDatabase.insertOrThrow(
            "mcp_batch_item",
            null,
            ContentValues().apply {
                put("batch_id", batchId)
                put("tx_id", txId)
                put("before_json", beforeJson)
                put("after_json", afterJson)
            },
        )
    }

    fun mcpBatch(id: String): BatchSummary? = readableDatabase.rawQuery(
        """
        SELECT b.id, b.tool, b.created_at, b.undone_at, b.client_name,
               (SELECT COUNT(*) FROM mcp_batch_item i WHERE i.batch_id = b.id),
               b.idempotency_key
        FROM mcp_batch b WHERE b.id = ?
        """.trimIndent(),
        arrayOf(id),
    ).use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        BatchSummary(
            id = cursor.getString(0),
            tool = cursor.getString(1),
            createdAt = cursor.getLong(2),
            undoneAt = if (cursor.isNull(3)) null else cursor.getLong(3),
            clientName = if (cursor.isNull(4)) null else cursor.getString(4),
            itemCount = cursor.getInt(5),
            idempotencyKey = if (cursor.isNull(6)) null else cursor.getString(6),
        )
    }

    fun mcpBatchItems(batchId: String): List<BatchItem> = readableDatabase.query(
        "mcp_batch_item",
        arrayOf("tx_id", "before_json", "after_json"),
        "batch_id = ?",
        arrayOf(batchId),
        null,
        null,
        "tx_id",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    BatchItem(
                        txId = cursor.getString(0),
                        beforeJson = if (cursor.isNull(1)) null else cursor.getString(1),
                        afterJson = if (cursor.isNull(2)) null else cursor.getString(2),
                    )
                )
            }
        }
    }

    fun markBatchUndone(id: String, at: Long) {
        writableDatabase.update(
            "mcp_batch",
            ContentValues().apply { put("undone_at", at) },
            "id = ? AND undone_at IS NULL",
            arrayOf(id),
        )
    }

    fun insertCategory(category: Category) = insertCategory(category, stamp())

    fun insertCategory(category: Category, stamp: SyncStamp) {
        writableDatabase.insertOrThrow("category", null, category.toValues(stamp))
    }

    fun updateCategory(category: Category) = updateCategory(category, stamp())

    fun updateCategory(category: Category, stamp: SyncStamp) {
        writableDatabase.update("category", category.toValues(stamp), "id = ?", arrayOf(category.id))
    }

    fun categoryById(id: String): Category? = readableDatabase.query(
        "category",
        arrayOf("id", "name", "type", "icon", "color", "sort_order"),
        "id = ?",
        arrayOf(id),
        null,
        null,
        null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toCategory() else null }

    /** 同一类型内按给定顺序重写 sort_order；另一类型不动。只给真的挪了位置的分类记修改时间。 */
    fun reorderCategories(type: TxType, orderedIds: List<String>) {
        val db = writableDatabase
        val current = mutableMapOf<String, Int>()
        db.rawQuery(
            "SELECT id, sort_order FROM category WHERE type = ?",
            arrayOf(type.name),
        ).use { cursor ->
            while (cursor.moveToNext()) current[cursor.getString(0)] = cursor.getInt(1)
        }
        val now = stamp()
        db.beginTransaction()
        try {
            orderedIds.forEachIndexed { index, id ->
                if (current[id] == index) return@forEachIndexed
                db.update(
                    "category",
                    ContentValues().apply {
                        put("sort_order", index)
                        put("updated_at", now.updatedAt)
                        put("updated_by", now.updatedBy)
                    },
                    "id = ? AND type = ?",
                    arrayOf(id, type.name),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteCategory(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            putTombstone(db, SyncEntityType.CATEGORY, id, stamp())
            db.delete("category", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 把某个分类下的所有流水转移到另一个分类。被挪的流水算一次修改。 */
    fun reassignCategory(fromId: String, toId: String) {
        val now = stamp()
        writableDatabase.update(
            "tx",
            ContentValues().apply {
                put("category_id", toId)
                put("updated_at", now.updatedAt)
                put("updated_by", now.updatedBy)
            },
            "category_id = ?",
            arrayOf(fromId),
        )
    }

    /** 删除分类以及它名下的所有流水 */
    fun deleteCategoryWithTransactions(id: String) {
        val db = writableDatabase
        val now = stamp()
        db.beginTransaction()
        try {
            tombstoneTransactions(db, "category_id = ?", arrayOf(id), now)
            putTombstone(db, SyncEntityType.CATEGORY, id, now)
            db.delete("tx", "category_id = ?", arrayOf(id))
            db.delete("category", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun putTombstone(
        db: SQLiteDatabase,
        entity: SyncEntityType,
        id: String,
        at: SyncStamp,
    ) {
        db.insertWithOnConflict(
            "sync_tombstone",
            null,
            ContentValues().apply {
                put("entity", entity.name)
                put("id", id)
                put("deleted_at", at.updatedAt)
                put("deleted_by", at.updatedBy)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun tombstoneTransactions(
        db: SQLiteDatabase,
        selection: String,
        args: Array<String>,
        at: SyncStamp,
    ) {
        db.rawQuery("SELECT id FROM tx WHERE $selection", args).use { cursor ->
            while (cursor.moveToNext()) {
                putTombstone(db, SyncEntityType.TRANSACTION, cursor.getString(0), at)
            }
        }
    }

    fun countTransactions(categoryId: String): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM tx WHERE category_id = ?", arrayOf(categoryId)).use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    fun nextCategoryOrder(): Int {
        readableDatabase.rawQuery("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM category", null).use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    fun upsertAutoMap(merchantKey: String, type: String, categoryId: String) {
        writableDatabase.insertWithOnConflict(
            "auto_map",
            null,
            ContentValues().apply {
                put("merchant_key", merchantKey)
                put("type", type)
                put("category_id", categoryId)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun findAutoMap(merchantKey: String, type: String): String? =
        readableDatabase.query(
            "auto_map",
            arrayOf("category_id"),
            "merchant_key = ? AND type = ?",
            arrayOf(merchantKey, type),
            null, null, null,
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun deleteAutoMapForCategory(categoryId: String) {
        writableDatabase.delete("auto_map", "category_id = ?", arrayOf(categoryId))
    }

    fun updateAutoMapCategory(fromId: String, toId: String) {
        writableDatabase.update(
            "auto_map",
            ContentValues().apply {
                put("category_id", toId)
                put("updated_at", System.currentTimeMillis())
            },
            "category_id = ?",
            arrayOf(fromId),
        )
    }

    fun allAutoMaps(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        readableDatabase.query(
            "auto_map",
            arrayOf("merchant_key", "type", "category_id"),
            null, null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                result[c.getString(0) + "|" + c.getString(1)] = c.getString(2)
            }
        }
        return result
    }

    /**
     * 生成演示数据，仅用于开发与验收。
     * 最近 [daysBack] 天，约 [count] 条，时间分布在 07:00–22:59。
     */
    fun seedDemoData(count: Int = 400, daysBack: Int = 180) {
        // 演示数据里额外准备几个"用户自定义"分类，方便验收分类管理后的效果
        val extras = listOf(
            Triple("咖啡", "meal", 0xFFF2A93E),
            Triple("宠物", "pet", 0xFF8B6CF2),
            Triple("订阅", "digital", 0xFF21B8C7),
            Triple("健身", "sport", 0xFFE05C9A),
        )
        val existing = categories()
        extras.forEach { (name, icon, color) ->
            if (existing.none { it.name == name }) {
                insertCategory(
                    Category(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        type = TxType.EXPENSE,
                        icon = icon,
                        color = color,
                        sortOrder = nextCategoryOrder(),
                    )
                )
            }
        }
        val all = categories()
        val expensePool = all.filter { it.type == TxType.EXPENSE }
        val incomePool = all.filter { it.type == TxType.INCOME }
        if (expensePool.isEmpty()) return

        val random = java.util.Random(20261121L)
        val notesByCategory = mapOf(
            "餐饮" to listOf("午饭", "外卖", "咖啡", "聚餐"),
            "购物" to listOf("超市", "衣服", "快递"),
            "交通" to listOf("地铁", "打车", "加油"),
            "娱乐" to listOf("电影", "游戏", "周末"),
            "居住" to listOf("房租", "水电", "物业"),
            "医疗" to listOf("药品", "门诊"),
            "学习" to listOf("买书", "课程"),
            "工资" to listOf("月薪"),
            "奖金" to listOf("年终奖"),
            "理财" to listOf("基金"),
            "咖啡" to listOf("瑞幸", "星巴克"),
            "宠物" to listOf("猫粮", "驱虫"),
            "订阅" to listOf("会员", "云盘"),
            "健身" to listOf("私教", "月卡"),
        )
        val db = writableDatabase
        db.beginTransaction()
        try {
            repeat(count) {
                val isIncome = incomePool.isNotEmpty() && random.nextInt(100) < 8
                val category = if (isIncome) {
                    incomePool[random.nextInt(incomePool.size)]
                } else {
                    expensePool[random.nextInt(expensePool.size)]
                }
                val amount: Long = if (isIncome) {
                    if (category.name == "工资") (8000 + random.nextInt(7000)) * 100L
                    else (200 + random.nextInt(2800)) * 100L
                } else if (random.nextInt(100) < 3) {
                    (1000 + random.nextInt(4000)) * 100L
                } else {
                    (8 + random.nextInt(313)) * 100L
                }
                val notePool = notesByCategory[category.name] ?: emptyList()
                val note = if (notePool.isEmpty() || random.nextInt(100) < 25) "" else {
                    notePool[random.nextInt(notePool.size)]
                }
                val calendar = java.util.Calendar.getInstance().apply {
                    timeInMillis = System.currentTimeMillis()
                    add(java.util.Calendar.DAY_OF_YEAR, -random.nextInt(daysBack + 1))
                    set(java.util.Calendar.HOUR_OF_DAY, 7 + random.nextInt(16))
                    set(java.util.Calendar.MINUTE, random.nextInt(60))
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                insertTx(
                    Tx(
                        id = UUID.randomUUID().toString(),
                        type = if (isIncome) TxType.INCOME else TxType.EXPENSE,
                        amount = amount,
                        categoryId = category.id,
                        note = note,
                        occurredAt = calendar.timeInMillis,
                    )
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearTransactions() {
        val db = writableDatabase
        val now = stamp()
        db.beginTransaction()
        try {
            tombstoneTransactions(db, "1 = 1", emptyArray(), now)
            db.rawQuery("SELECT id FROM import_batch", null).use { cursor ->
                while (cursor.moveToNext()) {
                    putTombstone(db, SyncEntityType.IMPORT_BATCH, cursor.getString(0), now)
                }
            }
            db.delete("tx", null, null)
            db.delete("import_batch", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 单事务写入一次导入：先补分类，再写流水和批次记录。
     * 任何一行失败都整体回滚，不会留下半批数据。
     */
    fun insertImport(newCategories: List<Category>, txs: List<Tx>, batch: ImportBatch) {
        val db = writableDatabase
        val now = stamp()
        db.beginTransaction()
        try {
            newCategories.forEach { db.insertOrThrow("category", null, it.toValues(now)) }
            txs.forEach { db.insertOrThrow("tx", null, it.toValues(now)) }
            db.insertOrThrow("import_batch", null, ContentValues().apply {
                put("id", batch.id)
                put("source", batch.source)
                put("label", batch.label)
                put("created_at", batch.createdAt)
                put("rows", batch.rows)
                put("file_hash", batch.fileHash)
                put("updated_at", now.updatedAt)
                put("updated_by", now.updatedBy)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun importBatches(): List<ImportBatch> = readableDatabase.rawQuery(
        """
        SELECT b.id, b.source, b.label, b.created_at, b.rows,
               (SELECT COUNT(*) FROM tx t WHERE t.import_batch = b.id) AS remaining,
               b.file_hash
        FROM import_batch b
        ORDER BY b.created_at DESC
        """.trimIndent(),
        null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    ImportBatch(
                        id = c.getString(0),
                        source = c.getString(1),
                        label = c.getString(2),
                        createdAt = c.getLong(3),
                        rows = c.getInt(4),
                        remaining = c.getInt(5),
                        fileHash = c.getString(6),
                    )
                )
            }
        }
    }

    /** 是否还有未删除的批次导入过同一个文件。 */
    fun hasImportHash(hash: String): Boolean {
        if (hash.isBlank()) return false
        readableDatabase.rawQuery(
            "SELECT 1 FROM import_batch WHERE file_hash = ? LIMIT 1",
            arrayOf(hash),
        ).use { return it.moveToFirst() }
    }

    /** 删除一次导入以及它写入的全部流水 */
    fun deleteImportBatch(id: String) {
        val db = writableDatabase
        val now = stamp()
        db.beginTransaction()
        try {
            tombstoneTransactions(db, "import_batch = ?", arrayOf(id), now)
            putTombstone(db, SyncEntityType.IMPORT_BATCH, id, now)
            db.delete("tx", "import_batch = ?", arrayOf(id))
            db.delete("import_batch", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 备份恢复：整体替换分类与流水（批次记录一并清空） */
    fun replaceAll(categories: List<Category>, txs: List<Tx>) {
        val db = writableDatabase
        val now = stamp()
        db.beginTransaction()
        try {
            val keepCategories = categories.mapTo(HashSet()) { it.id }
            val keepTxs = txs.mapTo(HashSet()) { it.id }
            db.rawQuery("SELECT id FROM category", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    if (id !in keepCategories) putTombstone(db, SyncEntityType.CATEGORY, id, now)
                }
            }
            db.rawQuery("SELECT id FROM tx", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    if (id !in keepTxs) putTombstone(db, SyncEntityType.TRANSACTION, id, now)
                }
            }
            db.rawQuery("SELECT id FROM import_batch", null).use { cursor ->
                while (cursor.moveToNext()) {
                    putTombstone(db, SyncEntityType.IMPORT_BATCH, cursor.getString(0), now)
                }
            }
            db.delete("tx", null, null)
            db.delete("category", null, null)
            db.delete("import_batch", null, null)
            categories.forEach { db.insertOrThrow("category", null, it.toValues(now)) }
            txs.forEach { db.insertOrThrow("tx", null, it.toValues(now)) }
            // 备份可能缺某个类型的分类；至少补一个「未分类」，保证恢复后还能继续记账。
            for (type in TxType.entries) {
                val hasCategory = db.rawQuery(
                    "SELECT 1 FROM category WHERE type = ? LIMIT 1",
                    arrayOf(type.name),
                ).use { it.moveToFirst() }
                if (!hasCategory) ensureUncategorized(db, type, now)
            }
            // 备份里如果还有 category_id = NULL 的流水，也归到真实的「未分类」
            for (type in TxType.entries) {
                val hasNull = db.rawQuery(
                    "SELECT 1 FROM tx WHERE type = ? AND category_id IS NULL LIMIT 1",
                    arrayOf(type.name),
                ).use { it.moveToFirst() }
                if (hasNull) {
                    val id = ensureUncategorized(db, type)
                    db.execSQL(
                        "UPDATE tx SET category_id = ? WHERE type = ? AND category_id IS NULL",
                        arrayOf(id, type.name),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 确保「未分类」是一个真实分类，返回它的 id。 */
    fun ensureUncategorized(type: TxType): String = ensureUncategorized(writableDatabase, type)

    private fun ensureUncategorized(
        db: SQLiteDatabase,
        type: TxType,
        at: SyncStamp = stamp(),
    ): String {
        val stableId = BuiltinCategories.uncategorizedId(type)
        if (stableId != null) {
            db.rawQuery("SELECT id FROM category WHERE id = ? LIMIT 1", arrayOf(stableId)).use {
                if (it.moveToFirst()) return stableId
            }
        }
        db.rawQuery(
            "SELECT id FROM category WHERE name = ? AND type = ? LIMIT 1",
            arrayOf(UNCATEGORIZED_NAME, type.name),
        ).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        val id = stableId ?: UUID.randomUUID().toString()
        val order = db.rawQuery("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM category", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        db.insertOrThrow(
            "category",
            null,
            Category(
                id = id,
                name = UNCATEGORIZED_NAME,
                type = type,
                icon = "uncategorized",
                color = 0xFF7C8794,
                sortOrder = order,
            ).toValues(at),
        )
        return id
    }

    /**
     * 旧版预置分类的图标语义不准：转账用钱包、退款用金额、未分类用通用分类。
     * 只在用户没有改过图标时替换，并 bump updated_at，让云端同步能收到这次修正。
     */
    private fun migrateCategoryIcons(db: SQLiteDatabase) {
        val at = stamp()
        val changes = listOf(
            Triple("builtin:EXPENSE:transfer", "saving", "transfer"),
            Triple("builtin:INCOME:transfer", "saving", "transfer"),
            Triple("builtin:INCOME:refund", "other_income", "refund"),
            Triple("builtin:EXPENSE:uncategorized", "other", "uncategorized"),
            Triple("builtin:INCOME:uncategorized", "other_income", "uncategorized"),
        )
        changes.forEach { (id, oldIcon, newIcon) ->
            db.execSQL(
                "UPDATE category SET icon = ?, updated_at = ?, updated_by = ? WHERE id = ? AND icon = ?",
                arrayOf<Any?>(newIcon, at.updatedAt, at.updatedBy, id, oldIcon),
            )
        }
    }

    /**
     * 把「类型和名字都还是预置值、而且正好一条」的分类换成固定 id。
     * 改过名、或多条同名的保留原 id，避免把用户自建的同名分类并错。
     */
    private fun migrateBuiltinCategoryIds(db: SQLiteDatabase) {
        BuiltinCategories.all().forEach { entry ->
            val targetExists = db.rawQuery(
                "SELECT 1 FROM category WHERE id = ? LIMIT 1",
                arrayOf(entry.id),
            ).use { it.moveToFirst() }
            if (targetExists) return@forEach
            val legacy = mutableListOf<String>()
            db.rawQuery(
                "SELECT id FROM category WHERE type = ? AND name = ?",
                arrayOf(entry.type.name, entry.name),
            ).use {
                while (it.moveToNext()) legacy.add(it.getString(0))
            }
            if (legacy.size != 1) return@forEach
            db.execSQL("UPDATE category SET id = ? WHERE id = ?", arrayOf(entry.id, legacy[0]))
            db.execSQL(
                "UPDATE tx SET category_id = ? WHERE category_id = ?",
                arrayOf(entry.id, legacy[0]),
            )
        }
    }

    /** 本机全部同步对象，带着各自的修改时间和墓碑。 */
    fun syncSnapshot(): SyncPayload {
        val categories = readableDatabase.query(
            "category",
            arrayOf("id", "name", "type", "icon", "color", "sort_order", "updated_at", "updated_by"),
            null, null, null, null, "sort_order",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        SyncedCategory(
                            id = cursor.getString(0),
                            name = cursor.getString(1),
                            type = cursor.getString(2),
                            icon = cursor.getString(3),
                            color = cursor.getLong(4),
                            sortOrder = cursor.getInt(5),
                            updatedAt = cursor.getLong(6),
                            updatedBy = cursor.getString(7),
                        )
                    )
                }
            }
        }

        val transactions = readableDatabase.query(
            "tx",
            arrayOf(
                "id", "type", "amount", "category_id", "note",
                "occurred_at", "import_batch", "updated_at", "updated_by",
            ),
            null, null, null, null, "occurred_at DESC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        SyncedTx(
                            id = cursor.getString(0),
                            type = cursor.getString(1),
                            amount = cursor.getLong(2),
                            categoryId = cursor.getString(3),
                            note = cursor.getString(4),
                            occurredAt = cursor.getLong(5),
                            importBatch = cursor.getString(6),
                            updatedAt = cursor.getLong(7),
                            updatedBy = cursor.getString(8),
                        )
                    )
                }
            }
        }

        val batches = readableDatabase.query(
            "import_batch",
            arrayOf("id", "source", "label", "created_at", "rows", "file_hash", "updated_at", "updated_by"),
            null, null, null, null, "created_at DESC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        SyncedImportBatch(
                            id = cursor.getString(0),
                            source = cursor.getString(1),
                            label = cursor.getString(2),
                            createdAt = cursor.getLong(3),
                            rows = cursor.getInt(4),
                            fileHash = cursor.getString(5),
                            updatedAt = cursor.getLong(6),
                            updatedBy = cursor.getString(7),
                        )
                    )
                }
            }
        }

        val tombstones = readableDatabase.query(
            "sync_tombstone",
            arrayOf("entity", "id", "deleted_at", "deleted_by"),
            null, null, null, null, null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val entity = runCatching {
                        SyncEntityType.valueOf(cursor.getString(0))
                    }.getOrNull() ?: continue
                    add(
                        SyncTombstone(
                            entity = entity,
                            id = cursor.getString(1),
                            deletedAt = cursor.getLong(2),
                            deletedBy = cursor.getString(3),
                        )
                    )
                }
            }
        }

        return SyncPayload(
            schemaVersion = SyncCodec.CURRENT_SCHEMA,
            syncedAt = clock(),
            categories = categories,
            transactions = transactions,
            importBatches = batches,
            tombstones = tombstones,
        )
    }

    /** 把合并后的整份快照写回本机，保留每条记录原来的修改时间。 */
    fun applySync(payload: SyncPayload) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tx", null, null)
            db.delete("category", null, null)
            db.delete("import_batch", null, null)
            db.delete("sync_tombstone", null, null)

            payload.categories.forEach { item ->
                db.insertOrThrow("category", null, ContentValues().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("type", item.type)
                    put("icon", item.icon)
                    put("color", item.color)
                    put("sort_order", item.sortOrder)
                    put("updated_at", item.updatedAt)
                    put("updated_by", item.updatedBy)
                })
            }
            payload.transactions.forEach { item ->
                db.insertOrThrow("tx", null, ContentValues().apply {
                    put("id", item.id)
                    put("type", item.type)
                    put("amount", item.amount)
                    put("category_id", item.categoryId)
                    put("note", item.note)
                    put("occurred_at", item.occurredAt)
                    put("import_batch", item.importBatch)
                    put("updated_at", item.updatedAt)
                    put("updated_by", item.updatedBy)
                })
            }
            payload.importBatches.forEach { item ->
                db.insertOrThrow("import_batch", null, ContentValues().apply {
                    put("id", item.id)
                    put("source", item.source)
                    put("label", item.label)
                    put("created_at", item.createdAt)
                    put("rows", item.rows)
                    put("file_hash", item.fileHash)
                    put("updated_at", item.updatedAt)
                    put("updated_by", item.updatedBy)
                })
            }
            payload.tombstones.forEach { item ->
                db.insertWithOnConflict("sync_tombstone", null, ContentValues().apply {
                    put("entity", item.entity.name)
                    put("id", item.id)
                    put("deleted_at", item.deletedAt)
                    put("deleted_by", item.deletedBy)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 打开同步时，把同步之前就存在的旧记录盖成这一刻。 */
    fun stampLegacyRecords(at: Long) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("updated_at", at)
            put("updated_by", deviceId)
        }
        db.beginTransaction()
        try {
            for (table in listOf("category", "tx", "import_batch")) {
                db.update(table, values, "updated_at = 0", null)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Tx.toValues(stamp: SyncStamp) = ContentValues().apply {
        put("id", id)
        put("type", type.name)
        put("amount", amount)
        put("category_id", categoryId)
        put("note", note)
        put("occurred_at", occurredAt)
        put("import_batch", importBatch)
        put("updated_at", stamp.updatedAt)
        put("updated_by", stamp.updatedBy)
    }

    private fun Category.toValues(stamp: SyncStamp) = ContentValues().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("icon", icon)
        put("color", color)
        put("sort_order", sortOrder)
        put("updated_at", stamp.updatedAt)
        put("updated_by", stamp.updatedBy)
    }

    /** 成功同步后清理过期历史：墓碑保留 180 天，MCP 批次/幂等记录保留 30 天。 */
    fun pruneHistory(now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "sync_tombstone",
                "deleted_at < ?",
                arrayOf((now - TOMBSTONE_KEEP_MS).toString()),
            )
            val cutoff = now - MCP_HISTORY_KEEP_MS
            db.execSQL(
                "DELETE FROM mcp_batch_item WHERE batch_id IN " +
                    "(SELECT id FROM mcp_batch WHERE created_at < ?)",
                arrayOf(cutoff.toString()),
            )
            db.delete("mcp_batch", "created_at < ?", arrayOf(cutoff.toString()))
            db.delete("mcp_idempotency", "created_at < ?", arrayOf(cutoff.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private companion object {
        const val DB_VERSION = 13
        const val TOMBSTONE_KEEP_MS = 180L * 24 * 60 * 60 * 1000
        const val MCP_HISTORY_KEEP_MS = 30L * 24 * 60 * 60 * 1000
    }
}

private inline fun <T> Cursor.mapAll(block: (Cursor) -> T): List<T> = buildList {
    while (moveToNext()) add(block(this@mapAll))
}

private fun Cursor.toCategory() = Category(
    id = getString(0),
    name = getString(1),
    type = TxType.valueOf(getString(2)),
    icon = getString(3),
    color = getLong(4),
    sortOrder = getInt(5),
)

private fun Cursor.toTx() = Tx(
    id = getString(0),
    type = TxType.valueOf(getString(1)),
    amount = getLong(2),
    categoryId = getString(3),
    note = getString(4),
    occurredAt = getLong(5),
    importBatch = getString(6),
)
