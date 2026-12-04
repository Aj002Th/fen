package app.fen.ui.icons

import app.fen.data.CategoryStyle
import androidx.compose.ui.graphics.vector.ImageVector

/** 图标选择器里可选的 key（顺序即展示顺序） */
val CategoryIconKeys: List<String> = CategoryStyle.icons

/**
 * 分类 → 线性图标。数据库里存的是 key，不是 emoji，
 * 这样换图标集 / 换风格时只改这一个文件。
 */
fun categoryIcon(key: String?): ImageVector = when (key) {
    "food" -> FenIcons.Restaurant
    "meal" -> FenIcons.LocalCafe
    "snack" -> FenIcons.Cake
    "transport" -> FenIcons.DirectionsBus
    "car" -> FenIcons.DirectionsCar
    "fuel" -> FenIcons.LocalGasStation
    "flight" -> FenIcons.Flight
    "shopping" -> FenIcons.ShoppingCart
    "clothes" -> FenIcons.Checkroom
    "digital" -> FenIcons.PhoneAndroid
    "necessity" -> FenIcons.Inventory2
    "beauty" -> FenIcons.Spa
    "entertainment" -> FenIcons.SportsEsports
    "movie" -> FenIcons.Movie
    "music" -> FenIcons.MusicNote
    "housing" -> FenIcons.Home
    "medical" -> FenIcons.MedicalServices
    "study" -> FenIcons.MenuBook
    "work" -> FenIcons.Work
    "sport" -> FenIcons.FitnessCenter
    "pet" -> FenIcons.Pets
    "child" -> FenIcons.ChildCare
    "social" -> FenIcons.Call
    "utilities" -> FenIcons.Bolt
    "network" -> FenIcons.Wifi
    "salary" -> FenIcons.Payments
    "bonus" -> FenIcons.CardGiftcard
    "invest" -> FenIcons.TrendingUp
    "other_income" -> FenIcons.AttachMoney
    "debt" -> FenIcons.AccountBalance
    "saving" -> FenIcons.Savings
    "transfer" -> FenIcons.SwapHoriz
    "refund" -> FenIcons.Replay
    "uncategorized" -> FenIcons.Label
    else -> FenIcons.Category
}
