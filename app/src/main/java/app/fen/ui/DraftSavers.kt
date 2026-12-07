package app.fen.ui

import androidx.compose.runtime.saveable.Saver
import app.fen.autobook.capture.BatchItem
import app.fen.autobook.model.ExtractorMode
import app.fen.autobook.model.ParsedBill
import app.fen.data.TxType
import org.json.JSONArray
import org.json.JSONObject

/** 把识别草稿和批量结果写进 saved instance state，旋转/进程重建后还能恢复。 */
val ParsedBillSaver: Saver<ParsedBill?, String> = Saver(
    save = { bill -> bill?.toJson()?.toString().orEmpty() },
    restore = { text ->
        if (text.isBlank()) null else runCatching { parsedBillFromJson(JSONObject(text)) }.getOrNull()
    },
)

val BatchItemsSaver: Saver<List<BatchItem>, String> = Saver(
    save = { items ->
        JSONArray().apply {
            items.forEach { item ->
                put(
                    JSONObject().apply {
                        put("bill", item.bill?.toJson() ?: JSONObject.NULL)
                        put("error", item.error ?: JSONObject.NULL)
                    }
                )
            }
        }.toString()
    },
    restore = { text ->
        runCatching {
            val array = JSONArray(text)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val bill = item.optJSONObject("bill")?.let(::parsedBillFromJson)
                    val error = item.stringOrNull("error")
                    add(BatchItem(bill, error))
                }
            }
        }.getOrDefault(emptyList())
    },
)

val BatchSelectedSaver: Saver<Set<Int>, String> = Saver(
    save = { it.joinToString(",") },
    restore = { text ->
        if (text.isBlank()) emptySet()
        else text.split(',').mapNotNull { it.toIntOrNull() }.toSet()
    },
)

private fun ParsedBill.toJson(): JSONObject = JSONObject().apply {
    put("amountMinor", amountMinor)
    put("type", type?.name ?: JSONObject.NULL)
    put("categoryId", categoryId ?: JSONObject.NULL)
    put("merchant", merchant)
    put("occurredAt", occurredAt)
    put("rawText", rawText)
    put("sourceId", sourceId ?: JSONObject.NULL)
    put("sourcePage", sourcePage ?: JSONObject.NULL)
    put("extractor", extractor.name)
    put("confidence", confidence.toDouble())
    put("evidence", JSONArray(evidence))
    put("timeGuessed", timeGuessed)
}

private fun parsedBillFromJson(json: JSONObject): ParsedBill = ParsedBill(
    amountMinor = json.optLong("amountMinor"),
    type = json.stringOrNull("type")?.let(TxType::valueOf),
    categoryId = json.stringOrNull("categoryId"),
    merchant = json.optString("merchant"),
    occurredAt = json.optLong("occurredAt"),
    rawText = json.optString("rawText"),
    sourceId = json.stringOrNull("sourceId"),
    sourcePage = json.stringOrNull("sourcePage"),
    extractor = runCatching { ExtractorMode.valueOf(json.optString("extractor")) }
        .getOrDefault(ExtractorMode.IMAGE),
    confidence = json.optDouble("confidence", 0.0).toFloat(),
    evidence = json.optJSONArray("evidence")?.let { array ->
        buildList {
            for (index in 0 until array.length()) {
                array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }.orEmpty(),
    timeGuessed = json.optBoolean("timeGuessed", false),
)

private fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
