package app.fen.ui.theme

import app.fen.data.CategoryStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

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

val OnInk = Color.White
val DeepInk = Color(0xFF15171B)
val Scrim = Color(0x40000000)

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

object FenAccent {
    val red = Color(0xFFF2583E)
    val blue = Color(0xFF3E8BF2)
    val green = Color(0xFF17A467)
    val amber = Color(0xFFF2A93E)
    val purple = Color(0xFF8B6CF2)
    val cyan = Color(0xFF21B8C7)
    val gray = Color(0xFF7C8794)
    val github = Color(0xFF24292F)

    val wechat = Color(0xFF07C160)
    val alipay = Color(0xFF1677FF)
    val jd = Color(0xFFE1251B)
    val meituan = Color(0xFFFFB300)
    val yimu = Color(0xFF2E9E5B)
    val mumu = Color(0xFF4CAF50)
    val qianji = Color(0xFF2468F2)
}

fun readableOn(background: Color): Color =
    if (background.luminance() > 0.62f) DeepInk else Color.White

val CategoryPalette = CategoryStyle.colors.map { Color(it) }

val CategoryColorValues = CategoryPalette.map { it.toArgb().toLong() and 0xFFFFFFFFL }
