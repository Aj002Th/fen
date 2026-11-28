package app.fen.mcp.write

import app.fen.data.Category
import app.fen.data.Snapshot
import app.fen.data.Tx
import app.fen.data.TxType
import app.fen.data.ledger.AddCategoryCommit
import app.fen.data.ledger.AddCommit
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
import app.fen.mcp.tools.ToolResult
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteServiceTest {

    private val food = Category("c-food", "餐饮", TxType.EXPENSE, "food", 0L, 0)
    private val salary = Category("c-salary", "工资", TxType.INCOME, "salary", 0L, 1)
    private val categories = listOf(food, salary)
    private val ledger = FakeLedger(categories)
    private var now = 1_700_000_000_000L
    private var idSeq = 0
    private val service = WriteService(ledger, ledger, { now }, { "id-${++idSeq}" })

    private fun tx(
        id: String = "tx-1",
        type: TxType = TxType.EXPENSE,
        amount: Long = 3_200,
        categoryId: String? = food.id,
    ) = Tx(id, type, amount, categoryId, "", now)

    private fun addArgs(
        key: String = "request-1",
        type: String = "expense",
        amount: String = "32.00",
        categoryId: String? = food.id,
    ) = buildJsonObject {
        put("client_request_id", key)
        put(
            "transactions",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", type)
                        put("amount", amount)
                        if (categoryId != null) put("category_id", categoryId)
                        put("occurred_at", "2026-11-20T12:00:00+08:00")
                    }
                )
            },
        )
    }

    @Test
    fun addsTransaction() {
        val result = service.add(addArgs())

        assertTrue(result is ToolResult.Ok)
        val payload = (result as ToolResult.Ok).payload
        assertTrue(payload["batch_id"]!!.toString().isNotBlank())
        assertEquals(1, ledger.txs.size)
    }

    @Test
    fun rejectsMoreThanTwenty() {
        val txs = buildJsonArray {
            repeat(21) {
                add(buildJsonObject {
                    put("type", "expense")
                    put("amount", "1")
                })
            }
        }
        val result = service.add(
            buildJsonObject {
                put("client_request_id", "request-1")
                put("transactions", txs)
            }
        )

        assertEquals("LIMIT_EXCEEDED", (result as ToolResult.Error).code)
    }

    @Test
    fun rejectsMoreThanConfiguredBatchLimit() {
        val limited = WriteService(ledger, ledger, { now }, { "id-${++idSeq}" }, batchLimit = { 3 })
        val txs = buildJsonArray {
            repeat(4) {
                add(buildJsonObject {
                    put("type", "expense")
                    put("amount", "1")
                })
            }
        }
        val addResult = limited.add(
            buildJsonObject {
                put("client_request_id", "request-limited")
                put("transactions", txs)
            }
        )
        assertEquals("LIMIT_EXCEEDED", (addResult as ToolResult.Error).code)

        val deleteResult = limited.delete(
            buildJsonObject {
                put("client_request_id", "request-delete-limited")
                put("ids", buildJsonArray { repeat(4) { add(JsonPrimitive("id-$it")) } })
            }
        )
        assertEquals("LIMIT_EXCEEDED", (deleteResult as ToolResult.Error).code)

        val updateResult = limited.updateMany(
            buildJsonObject {
                put("client_request_id", "request-update-limited")
                put(
                    "updates",
                    buildJsonArray {
                        repeat(4) {
                            add(
                                buildJsonObject {
                                    put("id", "id-$it")
                                    put("patch", buildJsonObject { put("amount", "1") })
                                }
                            )
                        }
                    },
                )
            }
        )
        assertEquals("LIMIT_EXCEEDED", (updateResult as ToolResult.Error).code)
    }

    @Test
    fun updatesManyInOneBatch() {
        ledger.txs += tx("a")
        ledger.txs += tx("b")
        val args = buildJsonObject {
            put("client_request_id", "request-batch")
            put(
                "updates",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", "a")
                            put("patch", buildJsonObject { put("amount", "1.00") })
                        }
                    )
                    add(
                        buildJsonObject {
                            put("id", "b")
                            put("patch", buildJsonObject { put("amount", "2.00") })
                        }
                    )
                },
            )
        }

        val result = service.updateMany(args)

        assertTrue(result is ToolResult.Ok)
        val payload = (result as ToolResult.Ok).payload
        assertEquals(2, payload["updated"]!!.jsonArray.size)
        assertEquals(100L, ledger.txs.first { it.id == "a" }.amount)
        assertEquals(200L, ledger.txs.first { it.id == "b" }.amount)
    }

    @Test
    fun updateManyRejectsDuplicateIds() {
        ledger.txs += tx("a")
        val args = buildJsonObject {
            put("client_request_id", "request-duplicate")
            put(
                "updates",
                buildJsonArray {
                    repeat(2) {
                        add(
                            buildJsonObject {
                                put("id", "a")
                                put("patch", buildJsonObject { put("amount", "1.00") })
                            }
                        )
                    }
                },
            )
        }

        val result = service.updateMany(args)

        assertEquals("VALIDATION", (result as ToolResult.Error).code)
    }

    @Test
    fun rejectsUnknownCategoryAndTypeMismatch() {
        val unknown = service.add(addArgs(categoryId = "missing"))
        assertEquals("VALIDATION", (unknown as ToolResult.Error).code)

        val mismatch = service.add(addArgs(key = "request-2", type = "income"))
        assertEquals("CATEGORY_TYPE_MISMATCH", (mismatch as ToolResult.Error).code)
    }

    @Test
    fun replaysSameRequestAndRejectsDifferentArguments() {
        val first = service.add(addArgs()) as ToolResult.Ok
        val replay = service.add(addArgs()) as ToolResult.Ok
        assertEquals(first.payload["batch_id"], replay.payload["batch_id"])

        val conflict = service.add(addArgs(amount = "33.00"))
        assertEquals("IDEMPOTENCY_CONFLICT", (conflict as ToolResult.Error).code)
    }

    @Test
    fun rejectsInvalidatedKey() {
        service.add(addArgs())
        val record = ledger.idem["request-1"]!!
        ledger.idem["request-1"] = record.copy(invalidatedAt = now)

        val result = service.add(addArgs())

        assertEquals("IDEMPOTENCY_INVALIDATED", (result as ToolResult.Error).code)
    }

    @Test
    fun updateRejectsTypeChangeWithoutNewCategory() {
        ledger.txs += tx()
        val args = buildJsonObject {
            put("client_request_id", "request-update")
            put("id", "tx-1")
            put(
                "patch",
                buildJsonObject { put("type", "income") },
            )
        }

        val result = service.update(args)

        assertEquals("CATEGORY_TYPE_MISMATCH", (result as ToolResult.Error).code)
    }

    @Test
    fun updateAcceptsTypeChangeWithNullCategory() {
        ledger.txs += tx()
        val args = buildJsonObject {
            put("client_request_id", "request-update")
            put("id", "tx-1")
            put(
                "patch",
                buildJsonObject {
                    put("type", "income")
                    put("category_id", kotlinx.serialization.json.JsonNull)
                },
            )
        }

        val result = service.update(args)

        assertTrue(result is ToolResult.Ok)
        assertEquals(TxType.INCOME, ledger.txs.single().type)
    }

    @Test
    fun deleteRejectsMissingRows() {
        ledger.txs += tx()
        val args = buildJsonObject {
            put("client_request_id", "request-delete")
            put("ids", buildJsonArray { add(JsonPrimitive("missing")) })
        }

        val result = service.delete(args)

        assertEquals("NOT_FOUND", (result as ToolResult.Error).code)
        assertEquals(1, ledger.txs.size)
    }

    @Test
    fun rejectsOutOfRangeOccurredAt() {
        val args = buildJsonObject {
            put("client_request_id", "request-1")
            put(
                "transactions",
                buildJsonArray {
                    add(buildJsonObject {
                        put("type", "expense")
                        put("amount", "1")
                        put("occurred_at", "1999-12-31T00:00:00+08:00")
                    })
                },
            )
        }

        assertEquals("VALIDATION", (service.add(args) as ToolResult.Error).code)
    }

    @Test
    fun addsCategoryWithDefaults() {
        val result = service.addCategories(
            buildJsonObject {
                put("client_request_id", "request-category-1")
                put(
                    "categories",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("type", "expense")
                            put("name", "咖啡")
                        })
                    },
                )
            }
        )

        assertTrue(result is ToolResult.Ok)
        val created = (result as ToolResult.Ok).payload["created"]!!.jsonArray.single().jsonObject
        assertEquals("咖啡", created["name"]!!.jsonPrimitive.content)
        assertEquals("food", created["icon"]!!.jsonPrimitive.content)
        assertEquals("#F2583E", created["color"]!!.jsonPrimitive.content)
        assertEquals(3, ledger.categories.size)
    }

    @Test
    fun addsCategoryWithIconAndColor() {
        val result = service.addCategories(
            buildJsonObject {
                put("client_request_id", "request-category-2")
                put(
                    "categories",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("type", "income")
                            put("name", "外快")
                            put("icon", "bonus")
                            put("color", "#3E8BF2")
                        })
                    },
                )
            }
        )

        assertTrue(result is ToolResult.Ok)
        val saved = ledger.categories.first { it.name == "外快" }
        assertEquals(TxType.INCOME, saved.type)
        assertEquals("bonus", saved.icon)
        assertEquals(0xFF3E8BF2, saved.color)
    }

    @Test
    fun rejectsBadCategoryFields() {
        fun args(name: String, icon: String? = null, color: String? = null) = buildJsonObject {
            put("client_request_id", "request-category-bad")
            put(
                "categories",
                buildJsonArray {
                    add(buildJsonObject {
                        put("type", "expense")
                        put("name", name)
                        if (icon != null) put("icon", icon)
                        if (color != null) put("color", color)
                    })
                },
            )
        }

        assertEquals("VALIDATION", (service.addCategories(args("名".repeat(9))) as ToolResult.Error).code)
        assertEquals("VALIDATION", (service.addCategories(args("咖啡", icon = "rocket")) as ToolResult.Error).code)
        assertEquals("VALIDATION", (service.addCategories(args("咖啡", color = "#123456")) as ToolResult.Error).code)
    }

    @Test
    fun updatesCategoryFields() {
        val result = service.updateCategories(
            buildJsonObject {
                put("client_request_id", "request-category-update")
                put(
                    "updates",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("id", food.id)
                            put(
                                "patch",
                                buildJsonObject {
                                    put("name", "吃饭")
                                    put("icon", "meal")
                                },
                            )
                        })
                    },
                )
            }
        )

        assertTrue(result is ToolResult.Ok)
        val saved = ledger.categories.first { it.id == food.id }
        assertEquals("吃饭", saved.name)
        assertEquals("meal", saved.icon)
        assertEquals(food.color, saved.color)
        assertEquals(food.type, saved.type)
    }

    @Test
    fun updateCategoryRejectsTypeChange() {
        val result = service.updateCategories(
            buildJsonObject {
                put("client_request_id", "request-category-type")
                put(
                    "updates",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("id", food.id)
                            put("patch", buildJsonObject { put("type", "income") })
                        })
                    },
                )
            }
        )

        assertEquals("VALIDATION", (result as ToolResult.Error).code)
    }

    @Test
    fun updateCategoryRejectsUnknownId() {
        val result = service.updateCategories(
            buildJsonObject {
                put("client_request_id", "request-category-missing")
                put(
                    "updates",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("id", "missing")
                            put("patch", buildJsonObject { put("name", "新的") })
                        })
                    },
                )
            }
        )

        assertEquals("NOT_FOUND", (result as ToolResult.Error).code)
    }

    private class FakeLedger(initialCategories: List<Category>) : LedgerReader, LedgerWriter {
        val txs = mutableListOf<Tx>()
        val categories = initialCategories.toMutableList()
        val idem = mutableMapOf<String, IdempotencyRecord>()

        override fun readSnapshot() = Snapshot(categories.toList(), txs.toList())

        override fun idempotency(key: String): IdempotencyRecord? = idem[key]

        override fun commitAdd(commit: AddCommit): CommitResult {
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            txs += commit.items
            return CommitResult(commit.items.map { it.id })
        }

        override fun commitUpdate(commit: UpdateCommit): CommitResult {
            val index = txs.indexOfFirst { it.id == commit.before.id }
            if (index >= 0) txs[index] = commit.after
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            return CommitResult(listOf(commit.after.id))
        }

        override fun commitUpdates(commit: UpdateBatchCommit): CommitResult {
            commit.items.forEach { entry ->
                val index = txs.indexOfFirst { it.id == entry.before.id }
                if (index >= 0) txs[index] = entry.after
            }
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            return CommitResult(commit.items.map { it.after.id })
        }

        override fun commitDelete(commit: DeleteCommit): CommitResult {
            txs.removeAll { tx -> commit.before.any { it.id == tx.id } }
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            return CommitResult(commit.before.map { it.id })
        }

        override fun commitAddCategories(commit: AddCategoryCommit): CommitResult {
            categories += commit.items
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            return CommitResult(commit.items.map { it.id })
        }

        override fun commitUpdateCategories(commit: UpdateCategoriesCommit): CommitResult {
            commit.items.forEach { entry ->
                val index = categories.indexOfFirst { it.id == entry.before.id }
                if (index >= 0) categories[index] = entry.after
            }
            idem[commit.meta.idempotencyKey] = IdempotencyRecord(
                commit.meta.idempotencyKey,
                commit.meta.tool,
                commit.meta.argsHash,
                commit.meta.responseJson,
                0,
                null,
            )
            return CommitResult(commit.items.map { it.after.id })
        }

        override fun undoBatch(batchId: String): UndoResult = UndoResult.Ok(batchId)

        override fun batch(batchId: String): BatchSummary? = null
    }
}
