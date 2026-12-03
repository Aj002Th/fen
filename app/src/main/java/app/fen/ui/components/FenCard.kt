package app.fen.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius

/**
 * 标准白色卡片。内容卡用 [FenRadius.card]，小列表卡/内嵌面板用 [FenRadius.tile]。
 * 页面里不要再直接写 Surface + RoundedCornerShape。
 */
@Composable
fun FenCard(
    modifier: Modifier = Modifier,
    radius: Dp = FenRadius.card,
    color: Color = Fen.colors.surface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    fillWidth: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(radius),
        color = color,
        modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}
