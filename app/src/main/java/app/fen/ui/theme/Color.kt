package app.fen.ui.theme

import app.fen.data.CategoryStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

// 现代极简：冷白底 + 纯白卡片 + 近黑文字 + 单一语义强调色
val Bg = Color(0xFFF4F5F7)
val Surface = Color(0xFFFFFFFF)
val SurfaceMuted = Color(0xFFEEF0F4)
val Ink = Color(0xFF15171B)
val InkSoft = Color(0xFF868C96)
val InkFaint = Color(0xFFB7BCC5)
val Divider = Color(0xFFEFF1F4)

val Expense = Color(0xFFF2583E)
val Income = Color(0xFF17A467)
val Link = Color(0xFF2F6BFF)
val Warning = Color(0xFFF2A93E)

/** ink 填充上的前景色：浅色主题白字，深色主题深字。 */
val OnInk = Color.White
val DeepInk = Color(0xFF15171B)
val Scrim = Color(0x40000000)

// 深色
val BgNight = Color(0xFF0F1013)
val SurfaceNight = Color(0xFF1A1C20)
val SurfaceMutedNight = Color(0xFF24272C)
val InkNight = Color(0xFFF3F4F6)
val InkSoftNight = Color(0xFF9BA1AB)
val DividerNight = Color(0xFF2A2D33)
val ExpenseNight = Color(0xFFFF6B52)
val IncomeNight = Color(0xFF35C98A)
val LinkNight = Color(0xFF6C9BFF)
val WarningNight = Color(0xFFF2B65C)

/**
 * 固定语义色：分类、功能图标、来源品牌共用，不随主题变化。
 * 与 CategoryStyle.colors 同源；新增颜色时两边一起改。
 */
object FenAccent {
    val red = Color(0xFFF2583E)
    val blue = Color(0xFF3E8BF2)
    val green = Color(0xFF17A467)
    val amber = Color(0xFFF2A93E)
    val purple = Color(0xFF8B6CF2)
    val pink = Color(0xFFE05C9A)
    val cyan = Color(0xFF21B8C7)
    val gray = Color(0xFF7C8794)
    val orange = Color(0xFFE07A3E)
    val slate = Color(0xFF5C6B8A)
    val github = Color(0xFF24292F)

    // 导入来源品牌色
    val wechat = Color(0xFF07C160)
    val alipay = Color(0xFF1677FF)
    val jd = Color(0xFFE1251B)
    val meituan = Color(0xFFFFB300)
    val yimu = Color(0xFF2E9E5B)
    val mumu = Color(0xFF4CAF50)
    val qianji = Color(0xFF2468F2)
}

/** 在任意彩色底上选可读前景：浅底深字，深底白字。 */
fun readableOn(background: Color): Color =
    if (background.luminance() > 0.62f) DeepInk else Color.White

// 分类底色（用于图标圆底，低饱和）；与 MCP 写入共用 CategoryStyle
val CategoryPalette = CategoryStyle.colors.map { Color(it) }

/** 存进数据库的 ARGB 值 */
val CategoryColorValues = CategoryPalette.map { it.toArgb().toLong() and 0xFFFFFFFFL }

