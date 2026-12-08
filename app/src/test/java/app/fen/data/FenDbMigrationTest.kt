package app.fen.data

import android.database.sqlite.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FenDbMigrationTest {

    private val context = RuntimeEnvironment.getApplication()
    private val databaseName = "fen-db-test.db"

    @Before
    fun cleanBefore() {
        context.deleteDatabase(databaseName)
    }

    @After
    fun cleanAfter() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `clean install seeds both uncategorized categories`() {
        val db = FenDb(context, name = databaseName, deviceId = "test-device")
        try {
            val categories = db.categories()
            assertTrue(categories.any { it.type == TxType.EXPENSE && it.name == "未分类" })
            assertTrue(categories.any { it.type == TxType.INCOME && it.name == "未分类" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `restoring an empty backup keeps a usable category per type`() {
        val db = FenDb(context, name = databaseName, deviceId = "test-device")
        try {
            db.replaceAll(emptyList(), emptyList())
            val categories = db.categories()
            assertEquals(1, categories.count { it.type == TxType.EXPENSE && it.name == "未分类" })
            assertEquals(1, categories.count { it.type == TxType.INCOME && it.name == "未分类" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `restoring null category transactions maps them to uncategorized`() {
        val db = FenDb(context, name = databaseName, deviceId = "test-device")
        try {
            db.replaceAll(
                categories = emptyList(),
                txs = listOf(
                    Tx(
                        id = "tx-1",
                        type = TxType.EXPENSE,
                        amount = 1234,
                        categoryId = null,
                        note = "restored",
                        occurredAt = 1_700_000_000_000,
                    )
                ),
            )
            val transaction = db.transactions().single()
            val uncategorized = db.categories().single {
                it.type == TxType.EXPENSE && it.name == "未分类"
            }
            assertEquals(uncategorized.id, transaction.categoryId)
        } finally {
            db.close()
        }
    }

    @Test
    fun `v12 database upgrades and migrates category icons`() {
        createV12Database()
        val db = FenDb(context, name = databaseName, deviceId = "test-device")
        try {
            val transfer = db.categories().single { it.id == "builtin:EXPENSE:transfer" }
            assertEquals("transfer", transfer.icon)
            assertTrue(db.categories().any { it.id == "builtin:EXPENSE:uncategorized" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `pruning removes old tombstones but keeps recent ones`() {
        val db = FenDb(context, name = databaseName, deviceId = "test-device")
        try {
            val now = 10_000_000_000_000L
            val old = now - 181L * 24 * 60 * 60 * 1000
            val recent = now - 10L * 24 * 60 * 60 * 1000
            db.writableDatabase.execSQL(
                "INSERT INTO sync_tombstone(entity, id, deleted_at, deleted_by) VALUES('TRANSACTION', 'old', ?, 'device')",
                arrayOf(old),
            )
            db.writableDatabase.execSQL(
                "INSERT INTO sync_tombstone(entity, id, deleted_at, deleted_by) VALUES('TRANSACTION', 'recent', ?, 'device')",
                arrayOf(recent),
            )
            db.pruneHistory(now)
            val remaining = db.writableDatabase.rawQuery(
                "SELECT id FROM sync_tombstone",
                null,
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertEquals(listOf("recent"), remaining)
        } finally {
            db.close()
        }
    }

    private fun createV12Database() {
        context.getDatabasePath(databaseName).parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(
            context.getDatabasePath(databaseName),
            null,
        )
        try {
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
            db.execSQL(
                """
                INSERT INTO category(id, name, type, icon, color, sort_order, updated_at, updated_by)
                VALUES ('builtin:EXPENSE:transfer', '转账', 'EXPENSE', 'saving', 1, 0, 1, 'old-device')
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO category(id, name, type, icon, color, sort_order, updated_at, updated_by)
                VALUES ('builtin:EXPENSE:uncategorized', '未分类', 'EXPENSE', 'other', 1, 1, 1, 'old-device')
                """.trimIndent()
            )
            db.version = 12
        } finally {
            db.close()
        }
    }
}
