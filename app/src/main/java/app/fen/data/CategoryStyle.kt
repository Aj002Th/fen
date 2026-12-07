package app.fen.data

object CategoryStyle {
    val icons: List<String> = listOf(
        "food", "meal", "transport", "car", "shopping", "clothes",
        "digital", "necessity", "beauty", "entertainment", "movie", "music",
        "housing", "medical", "study", "work", "sport", "pet",
        "child", "social", "utilities", "network", "salary", "bonus",
        "invest", "other_income", "saving", "transfer", "refund", "uncategorized",
    )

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

    val neutral: Long = 0xFF7C8794L

    val defaultIcon: String = icons.first()
    val defaultColor: Long = colors.first()

    fun isIcon(key: String): Boolean = key in icons

    fun isColor(color: Long): Boolean = color in colors
}

fun categoryColorHex(color: Long): String = "#%06X".format(color and 0xFFFFFFL)

fun parseCategoryColor(raw: String): Long? {
    if (!Regex("^#[0-9A-Fa-f]{6}$").matches(raw)) return null
    return 0xFF000000L or raw.substring(1).toLong(16)
}
