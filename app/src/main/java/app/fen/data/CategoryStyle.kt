package app.fen.data

/**
 * 分类可选的图标 key 和颜色。手机端图标选择器和 MCP 写入共用这一份，
 * 避免模型写出 UI 里没有的图标或颜色。
 */
object CategoryStyle {
    /** 顺序即图标选择器的展示顺序。 */
    val icons: List<String> = listOf(
        "food", "meal", "transport", "car", "shopping", "clothes",
        "digital", "necessity", "beauty", "entertainment", "movie", "music",
        "housing", "medical", "study", "work", "sport", "pet",
        "child", "social", "utilities", "network", "salary", "bonus",
        "invest", "other_income", "saving", "transfer", "refund", "uncategorized",
    )

    /** 调色板（ARGB）。顺序即颜色选择器的展示顺序。 */
    val colors: List<Long> = listOf(
        0xFFF2583E,
        0xFF3E8BF2,
        0xFF17A467,
        0xFFF2A93E,
        0xFF8B6CF2,
        0xFFE05C9A,
        0xFF21B8C7,
        0xFF7C8794,
        0xFF5C6B8A,
        0xFFE07A3E,
    )

    /** 未分类/中性色，和内置「未分类」一致。 */
    val neutral: Long = 0xFF7C8794L

    val defaultIcon: String = icons.first()
    val defaultColor: Long = colors.first()

    fun isIcon(key: String): Boolean = key in icons

    fun isColor(color: Long): Boolean = color in colors
}

/** 数据库里的 ARGB 转成 MCP 用的 `#RRGGBB`。 */
fun categoryColorHex(color: Long): String = "#%06X".format(color and 0xFFFFFFL)

/** 解析 `#RRGGBB` 并补成不透明 ARGB；格式不对返回 null。 */
fun parseCategoryColor(raw: String): Long? {
    if (!Regex("^#[0-9A-Fa-f]{6}$").matches(raw)) return null
    return 0xFF000000L or raw.substring(1).toLong(16)
}
