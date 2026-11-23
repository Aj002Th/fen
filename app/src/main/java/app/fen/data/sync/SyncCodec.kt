package app.fen.data.sync

import org.json.JSONArray
import org.json.JSONObject

/**
 * 解密后载荷的 JSON 编解码。
 *
 * 与手动备份（FenBackup）不同：这里是同步协议的一部分，
 * 需要保留每条记录的修改时间与设备，以及墓碑。
 */
object SyncCodec {

    const val CURRENT_SCHEMA = 1

    fun encode(payload: SyncPayload): String {
        val root = JSONObject()
        root.put("schema", payload.schemaVersion)
        root.put("syncedAt", payload.syncedAt)

        val categories = JSONArray()
        payload.categories.forEach { item ->
            categories.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("type", item.type)
                put("icon", item.icon)
                put("color", item.color)
                put("sortOrder", item.sortOrder)
                put("updatedAt", item.updatedAt)
                put("updatedBy", item.updatedBy)
            })
        }
        root.put("categories", categories)

        val transactions = JSONArray()
        payload.transactions.forEach { item ->
            transactions.put(JSONObject().apply {
                put("id", item.id)
                put("type", item.type)
                put("amount", item.amount)
                put("categoryId", item.categoryId ?: JSONObject.NULL)
                put("note", item.note)
                put("occurredAt", item.occurredAt)
                put("importBatch", item.importBatch ?: JSONObject.NULL)
                put("updatedAt", item.updatedAt)
                put("updatedBy", item.updatedBy)
            })
        }
        root.put("transactions", transactions)

        val batches = JSONArray()
        payload.importBatches.forEach { item ->
            batches.put(JSONObject().apply {
                put("id", item.id)
                put("source", item.source)
                put("label", item.label)
                put("createdAt", item.createdAt)
                put("rows", item.rows)
                put("fileHash", item.fileHash ?: JSONObject.NULL)
                put("updatedAt", item.updatedAt)
                put("updatedBy", item.updatedBy)
            })
        }
        root.put("importBatches", batches)

        val settings = JSONArray()
        payload.settings.forEach { item ->
            settings.put(JSONObject().apply {
                put("key", item.key)
                put("value", item.value)
                put("updatedAt", item.updatedAt)
                put("updatedBy", item.updatedBy)
            })
        }
        root.put("settings", settings)

        val tombstones = JSONArray()
        payload.tombstones.forEach { item ->
            tombstones.put(JSONObject().apply {
                put("entity", item.entity.name)
                put("id", item.id)
                put("deletedAt", item.deletedAt)
                put("deletedBy", item.deletedBy)
            })
        }
        root.put("tombstones", tombstones)

        return root.toString()
    }

    /** 不是同步载荷，或版本比本机认识的新时抛 IllegalArgumentException。 */
    fun decode(text: String): SyncPayload {
        val clean = text.removePrefix("\uFEFF").trim()
        require(clean.startsWith("{")) { "不是同步载荷" }
        val root = JSONObject(clean)
        val schema = root.optInt("schema", 0)
        require(schema in 1..CURRENT_SCHEMA) { "同步文件版本 $schema 需要更新的 Fen" }

        val categories = root.optJSONArray("categories").objects().mapNotNull { item ->
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            val type = item.optString("type").trim().uppercase()
            if (type != "EXPENSE" && type != "INCOME") return@mapNotNull null
            SyncedCategory(
                id = id,
                name = name,
                type = type,
                icon = item.optString("icon").ifBlank { "other" },
                color = item.optLong("color", 0L),
                sortOrder = item.optInt("sortOrder", 0),
                updatedAt = item.optLong("updatedAt", 0L),
                updatedBy = item.optString("updatedBy"),
            )
        }.distinctBy { it.id }

        val transactions = root.optJSONArray("transactions").objects().mapNotNull { item ->
            val id = item.optString("id").trim()
            if (id.isEmpty()) return@mapNotNull null
            val type = item.optString("type").trim().uppercase()
            if (type != "EXPENSE" && type != "INCOME") return@mapNotNull null
            SyncedTx(
                id = id,
                type = type,
                amount = kotlin.math.abs(item.optLong("amount", 0L)),
                categoryId = item.optString("categoryId").takeIf { it.isNotBlank() },
                note = item.optString("note"),
                occurredAt = item.optLong("occurredAt", 0L),
                importBatch = item.optString("importBatch").takeIf { it.isNotBlank() },
                updatedAt = item.optLong("updatedAt", 0L),
                updatedBy = item.optString("updatedBy"),
            )
        }.distinctBy { it.id }

        val batches = root.optJSONArray("importBatches").objects().mapNotNull { item ->
            val id = item.optString("id").trim()
            if (id.isEmpty()) return@mapNotNull null
            SyncedImportBatch(
                id = id,
                source = item.optString("source"),
                label = item.optString("label"),
                createdAt = item.optLong("createdAt", 0L),
                rows = item.optInt("rows", 0),
                fileHash = item.optString("fileHash").takeIf { it.isNotBlank() },
                updatedAt = item.optLong("updatedAt", 0L),
                updatedBy = item.optString("updatedBy"),
            )
        }.distinctBy { it.id }

        val settings = root.optJSONArray("settings").objects().mapNotNull { item ->
            val key = item.optString("key").trim()
            if (key.isEmpty()) return@mapNotNull null
            SyncedSetting(
                key = key,
                value = item.optString("value"),
                updatedAt = item.optLong("updatedAt", 0L),
                updatedBy = item.optString("updatedBy"),
            )
        }.distinctBy { it.key }

        val tombstones = root.optJSONArray("tombstones").objects().mapNotNull { item ->
            val id = item.optString("id").trim()
            if (id.isEmpty()) return@mapNotNull null
            val entity = runCatching {
                SyncEntityType.valueOf(item.optString("entity").trim().uppercase())
            }.getOrNull() ?: return@mapNotNull null
            SyncTombstone(
                entity = entity,
                id = id,
                deletedAt = item.optLong("deletedAt", 0L),
                deletedBy = item.optString("deletedBy"),
            )
        }.distinctBy { it.entity to it.id }

        return SyncPayload(
            schemaVersion = schema,
            syncedAt = root.optLong("syncedAt", 0L),
            categories = categories,
            transactions = transactions,
            importBatches = batches,
            settings = settings,
            tombstones = tombstones,
        )
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        val array = this ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let(::add)
            }
        }
    }
}
