package app.fen.ui.icons

import app.fen.data.CategoryStyle
import androidx.compose.ui.graphics.vector.ImageVector

val CategoryIconKeys: List<String> = CategoryStyle.icons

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
