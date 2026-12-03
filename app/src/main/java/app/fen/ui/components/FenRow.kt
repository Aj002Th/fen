package app.fen.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenSize
import app.fen.ui.theme.FenSpacing

/**
 * 设置/数据页统一一行：可选彩色图标（或自定义 leading）+ 标题副标题 + trailing + 箭头。
 * 不再为每个页面单独写 SettingItem / AboutRow。
 */
@Composable
fun FenRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = null,
    tint: Color = Fen.colors.inkSoft,
    badgeSize: Dp = FenSize.iconBadge,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = FenSpacing.rowHorizontal, vertical = FenSpacing.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> leading()
            icon != null -> IconBadge(icon, tint, size = badgeSize, iconSize = badgeSize * 0.5f)
        }
        if (leading != null || icon != null) Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Fen.colors.ink)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Fen.colors.inkSoft)
            }
        }
        trailing?.invoke(this)
        if (showChevron) {
            Spacer(Modifier.size(8.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = Fen.colors.inkFaint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
