package app.fen.data

import app.fen.data.exchange.UNCATEGORIZED_NAME

/**
 * 一个默认分类。新库种子、旧库升级和云端同步共用，避免几处各写一份。
 *
 * id 是固定的：两台新手机上的「餐饮」必须是同一条，同步时才能按 id 合并。
 * 升级已有数据库时，只给「类型和名字都还对得上、而且正好一条」的分类换 id，
 * 改过名或有多条同名的保留原 id，避免把用户自建的同名分类并错。
 */
data class BuiltinCategory(
    val id: String,
    val name: String,
    val type: TxType,
    val icon: String,
    val color: Long,
)

/** 升级排序时只需要的三列，不带 id、图标和颜色。 */
data class CategorySlot(
    val name: String,
    val type: TxType,
    val sortOrder: Int,
)

/** 升级时一行已有分类要改成的新顺序。 */
data class SortUpdate(
    val name: String,
    val type: TxType,
    val sortOrder: Int,
)

/** 一次升级要插入的分类，以及因此被往后挪的已有分类。 */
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

    /** 「未分类」也是真实分类，有固定 id，手工记账时能直接选。 */
    val uncategorized: List<BuiltinCategory> = listOf(
        BuiltinCategory("builtin:EXPENSE:uncategorized", UNCATEGORIZED_NAME, TxType.EXPENSE, "uncategorized", 0xFF7C8794),
        BuiltinCategory("builtin:INCOME:uncategorized", UNCATEGORIZED_NAME, TxType.INCOME, "uncategorized", 0xFF7C8794),
    )

    /** v9 才补上的三个。前面的七个支出、三个收入老库里已经有。 */
    val v9: List<BuiltinCategory> = listOf(expense.last(), income[3], income[4])

    /** 新库种子：全部预置分类，含未分类。 */
    fun all(): List<BuiltinCategory> = expense + income + uncategorized

    /** 按类型和名字找固定 id；改过名或未知名字返回 null。 */
    fun idFor(type: TxType, name: String): String? =
        all().firstOrNull { it.type == type && it.name == name }?.id

    fun uncategorizedId(type: TxType): String? = idFor(type, UNCATEGORIZED_NAME)
}

/**
 * 算出 v9 要补哪些分类、插在哪。
 * 同名同方向已经有就跳过；该方向有「未分类」就插在它前面，没有就追加到末尾。
 */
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
