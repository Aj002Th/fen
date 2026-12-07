package app.fen.ui.theme

import androidx.compose.ui.unit.dp

/** 圆角语义尺度；同一种组件只取一个值，不要写近似值。 */
object FenRadius {
    /** 进度条、极小标签 */
    val micro = 8.dp
    /** 分段内块、迷你 chip */
    val chipInner = 10.dp
    /** 筛选 chip、标签 */
    val chip = 12.dp
    /** 搜索框、输入框 */
    val field = 14.dp
    /** 小列表卡、内嵌面板、按钮 */
    val tile = 16.dp
    /** 标准内容卡：汇总、日账单、设置组、统计卡 */
    val card = 22.dp
    /** 底部弹层、对话框 */
    val sheet = 28.dp
}

/** 页面与卡片间距；页面级统一用这里的值。 */
object FenSpacing {
    val screenH = 20.dp
    val screenTop = 10.dp
    val screenBottom = 32.dp
    /** 有悬浮底栏时给列表的底部留白 */
    val screenBottomWithBar = 96.dp
    val sectionTop = 20.dp
    val sectionGap = 8.dp
    val cardPadding = 18.dp
    val rowHorizontal = 14.dp
    val rowVertical = 12.dp
    val gap = 8.dp
    val gapLarge = 14.dp
}

/** 常用控件尺寸。 */
object FenSize {
    val action = 52.dp
    val actionCompact = 50.dp
    val iconButton = 40.dp
    val iconBadge = 36.dp
    val iconBadgeLarge = 40.dp
    /** 平板/折叠屏上页面内容的最大宽度。 */
    val contentMaxWidth = 720.dp
}
