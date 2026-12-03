package app.fen.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.fen.data.sync.CloudSyncState
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenRow
import app.fen.ui.components.FenTopBar
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenAccent
import app.fen.ui.theme.FenSpacing
import app.fen.ui.theme.money
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 数据概览 + 操作入口：低频数据操作从设置里收拢到这里。 */
@Composable
fun DataManagementScreen(
    transactionCount: Int,
    categoryCount: Int,
    batchCount: Int,
    lastImportAt: Long?,
    cloudState: CloudSyncState,
    onBack: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenImportHistory: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = FenSpacing.screenH,
            end = FenSpacing.screenH,
            bottom = FenSpacing.screenBottom,
        ),
    ) {
        item { FenTopBar(title = "数据管理", onBack = onBack) }

        item {
            SectionLabel(
                "数据概览",
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            )
        }
        item {
            FenCard(contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$transactionCount",
                        style = MaterialTheme.typography.headlineLarge.money(),
                        color = Fen.colors.ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "条记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Metric("分类", "$categoryCount", Modifier.weight(1f))
                    Metric("导入", "$batchCount 次", Modifier.weight(1f))
                    Metric(
                        "上次导入",
                        lastImportAt?.let(::formatDay) ?: "—",
                        Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(14.dp))
                RowDivider(startInset = 0.dp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(cloudTint(cloudState)),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "云端同步",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.ink,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = cloudText(cloudState),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cloudTint(cloudState),
                    )
                }
            }
        }

        item {
            SectionLabel(
                "数据操作",
                modifier = Modifier.padding(top = FenSpacing.sectionTop, bottom = 8.dp),
            )
        }
        item {
            FenCard {
                Column {
                    FenRow(
                        title = "导入账单",
                        subtitle = "微信、支付宝、京东、iCost、CSV / Excel",
                        icon = Icons.Outlined.Download,
                        tint = FenAccent.amber,
                        onClick = onOpenImport,
                    )
                    RowDivider()
                    FenRow(
                        title = "导出 CSV",
                        subtitle = "按时间、收支和分类筛选后分享",
                        icon = Icons.Outlined.Upload,
                        tint = FenAccent.blue,
                        onClick = onOpenExport,
                    )
                    RowDivider()
                    FenRow(
                        title = "备份与云端同步",
                        subtitle = "JSON 备份、恢复和 WebDAV 加密同步",
                        icon = Icons.Outlined.Cloud,
                        tint = FenAccent.purple,
                        onClick = onOpenBackup,
                    )
                    RowDivider()
                    FenRow(
                        title = "导入记录",
                        subtitle = if (batchCount > 0) {
                            "$batchCount 次导入，可查看或撤销"
                        } else {
                            "还没有导入记录"
                        },
                        icon = Icons.Outlined.History,
                        tint = FenAccent.gray,
                        onClick = onOpenImportHistory,
                    )
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Fen.colors.inkSoft,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.money(),
            color = Fen.colors.ink,
        )
    }
}

private fun cloudText(state: CloudSyncState): String = when {
    !state.enabled -> "未开启"
    state.syncing -> "正在同步…"
    state.error != null -> "同步失败"
    state.lastSyncAt > 0 -> "已开启 · ${formatTime(state.lastSyncAt)}"
    else -> "已开启 · 还没同步过"
}

@Composable
private fun cloudTint(state: CloudSyncState): Color = when {
    !state.enabled -> Fen.colors.inkFaint
    state.error != null -> Fen.colors.expense
    else -> Fen.colors.income
}

private fun formatDay(millis: Long): String =
    DateTimeFormatter.ofPattern("M月d日")
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

private fun formatTime(millis: Long): String =
    DateTimeFormatter.ofPattern("M月d日 HH:mm")
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
