package app.fen.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.readableOn

/** 统一筛选/选择 chip：12dp 圆角，选中用 accent 底 + 可读前景。 */
@Composable
fun FenChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Fen.colors.ink,
    enabled: Boolean = true,
    container: Color = Fen.colors.surface,
) {
    val background = if (selected) accent else container
    val content = if (selected) readableOn(accent) else Fen.colors.inkSoft
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(FenRadius.chip),
        color = background,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}
