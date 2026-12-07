package app.fen.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fen.data.TxType
import app.fen.ui.theme.Fen
import app.fen.ui.theme.money
import app.fen.util.formatMoney

/**
 * 明细/搜索结果共用的一行：分类图标 + 分类名 + 副标题 + 收支金额。
 * 不传 onClick/onLongClick 时是一行静态展示。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionRow(
    categoryName: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    type: TxType,
    amount: Long,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val clickable = if (onClick != null || onLongClick != null) {
        val edit = onClick
        val delete = onLongClick
        Modifier
            .combinedClickable(
                onClick = { edit?.invoke() },
                onLongClick = delete,
            )
            .semantics {
                customActions = buildList {
                    edit?.let {
                        add(CustomAccessibilityAction("编辑") {
                            it()
                            true
                        })
                    }
                    delete?.let {
                        add(CustomAccessibilityAction("删除") {
                            it()
                            true
                        })
                    }
                }
            }
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickable)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon = icon, color = tint, size = 40.dp, iconSize = 20.dp)
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = categoryName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = Fen.colors.inkSoft,
                maxLines = 1,
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = when (type) {
                TxType.EXPENSE -> "-" + formatMoney(amount)
                TxType.INCOME -> "+" + formatMoney(amount)
            },
            style = MaterialTheme.typography.titleMedium.money(),
            color = when (type) {
                TxType.EXPENSE -> Fen.colors.expense
                TxType.INCOME -> Fen.colors.income
            },
            maxLines = 1,
        )
    }
}
