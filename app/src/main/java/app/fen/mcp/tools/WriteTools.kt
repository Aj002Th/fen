package app.fen.mcp.tools

import app.fen.data.CategoryStyle
import app.fen.data.categoryColorHex
import app.fen.mcp.write.WriteService
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class WriteTools(
    private val service: WriteService,
    private val batchLimit: () -> Int = { 20 },
) {

    fun descriptors(): List<ToolDescriptor> = listOf(
        ToolDescriptor(
            name = "add_transactions",
            description = "批量新增流水（1–${batchLimit()} 条）。amount 用元字符串；category_id 来自 list_categories；client_request_id 用于幂等重试。",
            inputSchema = addSchema(),
            kind = ToolKind.WRITE,
            handler = { args -> service.add(args) },
        ),
        ToolDescriptor(
            name = "update_transactions",
            description = "批量修改流水（1–${batchLimit()} 条）。每条给 id 和 patch；整批一个事务、一个撤销批次。",
            inputSchema = updateManySchema(),
            kind = ToolKind.WRITE,
            handler = { args -> service.updateMany(args) },
        ),
        ToolDescriptor(
            name = "delete_transactions",
            description = "删除 1–${batchLimit()} 条流水。会记录批次，可在手机上整批撤销。",
            inputSchema = deleteSchema(),
            kind = ToolKind.WRITE,
            handler = { args -> service.delete(args) },
        ),
        ToolDescriptor(
            name = "add_categories",
            description = "批量新增分类（1–${batchLimit()} 条）。type 为 expense/income；name 最多 8 个字；icon 和 color 可省略，默认 food 和珊瑚红。颜色用 #RRGGBB，只接受 list_categories 里的调色板。",
            inputSchema = addCategoriesSchema(),
            kind = ToolKind.WRITE,
            handler = { args -> service.addCategories(args) },
        ),
        ToolDescriptor(
            name = "update_categories",
            description = "批量修改分类（1–${batchLimit()} 条）：按 id 改名称、图标或颜色，不能改类型。patch 里只传要改的字段。",
            inputSchema = updateCategoriesSchema(),
            kind = ToolKind.WRITE,
            handler = { args -> service.updateCategories(args) },
        ),
    )

    private fun addSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(listOf(JsonPrimitive("client_request_id"), JsonPrimitive("transactions"))))
        put(
            "properties",
            buildJsonObject {
                put("client_request_id", idProperty())
                put(
                    "transactions",
                    buildJsonObject {
                        put("type", "array")
                        put("minItems", 1)
                        put("maxItems", batchLimit())
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "object")
                                put("additionalProperties", false)
                                put("required", JsonArray(listOf(JsonPrimitive("type"), JsonPrimitive("amount"))))
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("type", enumProperty(listOf("expense", "income")))
                                        put("amount", amountProperty())
                                        put("category_id", nullableStringProperty())
                                        put("note", stringProperty("备注，最多 200 字", maxLength = 200))
                                        put("occurred_at", stringProperty("ISO-8601 带时区；缺省为现在"))
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun updateManySchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(listOf(JsonPrimitive("client_request_id"), JsonPrimitive("updates"))))
        put(
            "properties",
            buildJsonObject {
                put("client_request_id", idProperty())
                put(
                    "updates",
                    buildJsonObject {
                        put("type", "array")
                        put("minItems", 1)
                        put("maxItems", batchLimit())
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "object")
                                put("additionalProperties", false)
                                put(
                                    "required",
                                    JsonArray(listOf(JsonPrimitive("id"), JsonPrimitive("patch"))),
                                )
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("id", stringProperty("流水 id"))
                                        put("patch", patchSchema())
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun patchSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put(
            "properties",
            buildJsonObject {
                put("type", enumProperty(listOf("expense", "income")))
                put("amount", amountProperty())
                put("category_id", nullableStringProperty())
                put("note", stringProperty("备注，最多 200 字", maxLength = 200))
                put("occurred_at", stringProperty("ISO-8601 带时区"))
            },
        )
    }

    private fun deleteSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(listOf(JsonPrimitive("ids"), JsonPrimitive("client_request_id"))))
        put(
            "properties",
            buildJsonObject {
                put(
                    "ids",
                    buildJsonObject {
                        put("type", "array")
                        put("minItems", 1)
                        put("maxItems", batchLimit())
                        put("items", buildJsonObject { put("type", "string") })
                    },
                )
                put("client_request_id", idProperty())
            },
        )
    }

    private fun addCategoriesSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(listOf(JsonPrimitive("client_request_id"), JsonPrimitive("categories"))))
        put(
            "properties",
            buildJsonObject {
                put("client_request_id", idProperty())
                put(
                    "categories",
                    buildJsonObject {
                        put("type", "array")
                        put("minItems", 1)
                        put("maxItems", batchLimit())
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "object")
                                put("additionalProperties", false)
                                put("required", JsonArray(listOf(JsonPrimitive("type"), JsonPrimitive("name"))))
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("type", enumProperty(listOf("expense", "income")))
                                        put("name", stringProperty("分类名称，最多 8 个字", maxLength = 8))
                                        put("icon", enumProperty(CategoryStyle.icons))
                                        put("color", colorProperty())
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun updateCategoriesSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(listOf(JsonPrimitive("client_request_id"), JsonPrimitive("updates"))))
        put(
            "properties",
            buildJsonObject {
                put("client_request_id", idProperty())
                put(
                    "updates",
                    buildJsonObject {
                        put("type", "array")
                        put("minItems", 1)
                        put("maxItems", batchLimit())
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "object")
                                put("additionalProperties", false)
                                put(
                                    "required",
                                    JsonArray(listOf(JsonPrimitive("id"), JsonPrimitive("patch"))),
                                )
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("id", stringProperty("分类 id，来自 list_categories"))
                                        put(
                                            "patch",
                                            buildJsonObject {
                                                put("type", "object")
                                                put("additionalProperties", false)
                                                put(
                                                    "properties",
                                                    buildJsonObject {
                                                        put("name", stringProperty("分类名称，最多 8 个字", maxLength = 8))
                                                        put("icon", enumProperty(CategoryStyle.icons))
                                                        put("color", colorProperty())
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun colorProperty(): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", "颜色 #RRGGBB，只接受现有调色板")
        put("enum", JsonArray(CategoryStyle.colors.map { JsonPrimitive(categoryColorHex(it)) }))
    }

    private fun idProperty(): JsonObject = buildJsonObject {
        put("type", "string")
        put("minLength", 8)
        put("maxLength", 64)
        put("description", "幂等键；相同请求重试不会重复写入")
    }

    private fun amountProperty(): JsonObject = buildJsonObject {
        put("type", "string")
        put("pattern", "^\\d{1,9}(\\.\\d{1,2})?$")
        put("description", "金额（元），如 32.50")
    }

    private fun nullableStringProperty(): JsonObject = buildJsonObject {
        put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
        put("description", "分类 id；可显式传 null")
    }

    private fun stringProperty(description: String, maxLength: Int? = null): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", description)
        if (maxLength != null) put("maxLength", maxLength)
    }

    private fun enumProperty(values: List<String>): JsonObject = buildJsonObject {
        put("type", "string")
        put("enum", JsonArray(values.map { JsonPrimitive(it) }))
    }
}
