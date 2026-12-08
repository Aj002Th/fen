package app.fen.data

import app.fen.data.exchange.UNCATEGORIZED_NAME

data class BuiltinCategory(
    val id: String,
    val name: String,
    val type: TxType,
    val icon: String,
    val color: Long,
)

data class CategorySlot(
    val name: String,
    val type: TxType,
    val sortOrder: Int,
)

data class SortUpdate(
    val name: String,
    val type: TxType,
    val sortOrder: Int,
)

data class V9Plan(
    val inserts: List<Pair<BuiltinCategory, Int>>,
    val sortUpdates: List<SortUpdate>,
)

object BuiltinCategories {

    const val UNCATEGORIZED = UNCATEGORIZED_NAME

    val expense: List<BuiltinCategory> = listOf(
        BuiltinCategory("builtin:EXPENSE:food", "餐饮", TxType.EXPENSE, "food", 0xFFF2583E),
        BuiltinCategory("builtin:EXPENSE:shopping", "购物", TxType.EXPENSE, "shopping", 0xFF3E8BF2),
        BuiltinCategory("builtin:EXPENSE:transport", "交通", TxType.EXPENSE, "transport", 0xFF17A467),
        BuiltinCategory("builtin:EXPENSE:entertainment", "娱乐", TxType.EXPENSE, "entertainment", 0xFFF2A93E),
        BuiltinCategory("builtin:EXPENSE:housing", "居住", TxType.EXPENSE, "housing", 0xFF8B6CF2),
        BuiltinCategory("builtin:EXPENSE:medical", "医疗", TxType.EXPENSE, "medical", 0xFFE05C9A),
        BuiltinCategory("builtin:EXPENSE:study", "学习", TxType.EXPENSE, "study", 0xFF21B8C7),
        BuiltinCategory("builtin:EXPENSE:transfer", "转账", TxType.EXPENSE, "transfer", 0xFF5C6B8A),
    )

    val income: List<BuiltinCategory> = listOf(
        BuiltinCategory("builtin:INCOME:salary", "工资", TxType.INCOME, "salary", 0xFF17A467),
        BuiltinCategory("builtin:INCOME:bonus", "奖金", TxType.INCOME, "bonus", 0xFF3E8BF2),
        BuiltinCategory("builtin:INCOME:invest", "理财", TxType.INCOME, "invest", 0xFF8B6CF2),
        BuiltinCategory("builtin:INCOME:transfer", "转账", TxType.INCOME, "transfer", 0xFF5C6B8A),
        BuiltinCategory("builtin:INCOME:refund", "退款", TxType.INCOME, "refund", 0xFFE07A3E),
    )

    val uncategorized: List<BuiltinCategory> = listOf(
        BuiltinCategory("builtin:EXPENSE:uncategorized", UNCATEGORIZED_NAME, TxType.EXPENSE, "uncategorized", 0xFF7C8794),
        BuiltinCategory("builtin:INCOME:uncategorized", UNCATEGORIZED_NAME, TxType.INCOME, "uncategorized", 0xFF7C8794),
    )

    val v9: List<BuiltinCategory> = listOf(expense.last(), income[3], income[4])

    fun all(): List<BuiltinCategory> = expense + income + uncategorized

    fun idFor(type: TxType, name: String): String? =
        all().firstOrNull { it.type == type && it.name == name }?.id

    fun uncategorizedId(type: TxType): String? = idFor(type, UNCATEGORIZED_NAME)
}

fun planV9(existing: List<CategorySlot>): V9Plan {
    val orders = existing.associate { (it.type to it.name) to it.sortOrder }.toMutableMap()
    val original = orders.toMap()
    val inserts = mutableListOf<Pair<BuiltinCategory, Int>>()

    for (category in BuiltinCategories.v9) {
        val key = category.type to category.name
        if (orders.containsKey(key)) continue

        val uncategorized = orders[category.type to UNCATEGORIZED_NAME]
        val order = if (uncategorized != null) {
            orders.keys
                .filter { it.first == category.type && orders.getValue(it) >= uncategorized }
                .forEach { orders[it] = orders.getValue(it) + 1 }
            uncategorized
        } else {
            (orders.values.maxOrNull() ?: -1) + 1
        }
        orders[key] = order
        inserts.add(category to order)
    }

    val sortUpdates = original
        .filter { (key, order) -> orders.getValue(key) != order }
        .map { (key, _) -> SortUpdate(key.second, key.first, orders.getValue(key)) }
    return V9Plan(inserts, sortUpdates)
}
