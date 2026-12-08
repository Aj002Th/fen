package app.fen.data

import android.database.sqlite.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FenDbUpgradeMatrixTest {

    private val context = RuntimeEnvironment.getApplication()
    private val databaseName = "fen-upgrade-matrix.db"

    @After
    fun clean() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `every supported historical version upgrades to a usable ledger`() {
        listOf(1, 3, 5, 8, 10, 11, 12).forEach { version ->
            context.deleteDatabase(databaseName)
            createLegacyDatabase(version)
            val db = FenDb(context, name = databaseName, deviceId = "test-device")
            try {
                val categories = db.categories()
                assertTrue("v$version 缺支出未分类", categories.any {
                    it.type == TxType.EXPENSE && it.name == "未分类"
                })
                assertTrue("v$version 缺收入未分类", categories.any {
                    it.type == TxType.INCOME && it.name == "未分类"
                })
                assertNotNull(
                    "v$version 缺转账分类",
                    categories.firstOrNull { it.name == "转账" },
                )

                val transfer = categories.first { it.name == "转账" }
                assertEquals("v$version 转账图标没有迁移", "transfer", transfer.icon)

                val transactions = db.transactions()
                if (version < 3) {
                    assertTrue("v$version 应该重建数据库", transactions.isEmpty())
                } else if (version < 8) {
                    assertEquals("v$version 的空分类流水没有归入未分类", 1, transactions.size)
                    assertNotNull("v$version 恢复了 NULL 分类", transactions.single().categoryId)
                }
                assertTrue("v$version 缺少同步列", db.columns("tx").contains("updated_at"))
            } finally {
                db.close()
            }
        }
    }

    private fun createLegacyDatabase(version: Int) {
        context.getDatabasePath(databaseName).parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(
            context.getDatabasePath(databaseName),
            null,
        )
        try {
            val hasParent = version in 3..4
            val hasSync = version >= 12
            db.execSQL(
                buildString {
                    append("CREATE TABLE category(")
                    append("id TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, ")
                    append("icon TEXT NOT NULL DEFAULT 'other', color INTEGER NOT NULL, ")
                    append("sort_order INTEGER NOT NULL DEFAULT 0")
                    if (hasParent) append(", parent_id TEXT")
                    if (hasSync) {
                        append(", updated_at INTEGER NOT NULL DEFAULT 0")
                        append(", updated_by TEXT NOT NULL DEFAULT ''")
                    }
                    append(")")
                }
            )
            db.execSQL(
                buildString {
                    append("CREATE TABLE tx(")
                    append("id TEXT PRIMARY KEY, type TEXT NOT NULL, amount INTEGER NOT NULL, ")
                    append("category_id TEXT, note TEXT NOT NULL DEFAULT '', ")
                    append("occurred_at INTEGER NOT NULL")
                    if (hasSync) {
                        append(", import_batch TEXT")
                        append(", updated_at INTEGER NOT NULL DEFAULT 0")
                        append(", updated_by TEXT NOT NULL DEFAULT ''")
                    }
                    append(")")
                }
            )
            if (hasSync) {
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
            }

            val transferId = if (hasParent) "legacy-transfer" else "builtin:EXPENSE:transfer"
            db.execSQL(
                buildString {
                    append("INSERT INTO category(id, name, type, icon, color, sort_order")
                    if (hasParent) append(", parent_id")
                    if (hasSync) append(", updated_at, updated_by")
                    append(") VALUES (?, '转账', 'EXPENSE', 'saving', 1, 0")
                    if (hasParent) append(", NULL")
                    if (hasSync) append(", 1, 'old-device'")
                    append(")")
                },
                arrayOf(transferId),
            )
            if (version >= 8) {
                db.execSQL(
                    "INSERT INTO category(id, name, type, icon, color, sort_order) " +
                        "VALUES ('builtin:EXPENSE:uncategorized', '未分类', 'EXPENSE', 'other', 1, 1)"
                )
                db.execSQL(
                    "INSERT INTO category(id, name, type, icon, color, sort_order) " +
                        "VALUES ('builtin:INCOME:uncategorized', '未分类', 'INCOME', 'other', 1, 2)"
                )
            }
            if (version < 8) {
                db.execSQL(
                    "INSERT INTO tx(id, type, amount, category_id, note, occurred_at) " +
                        "VALUES ('legacy-tx', 'EXPENSE', 100, NULL, '', 1)"
                )
            }
            db.version = version
        } finally {
            db.close()
        }
    }

    private fun FenDb.columns(table: String): List<String> =
        writableDatabase.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
            }
        }
}
