package app.fen.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenRow
import app.fen.ui.components.FenTopBar
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenAccent
import app.fen.ui.theme.FenSpacing

/** 数据中枢：导入、导出、备份/云同步、导入记录从设置里收拢到这里。 */
@Composable
fun DataManagementScreen(
    batchCount: Int,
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
            Text(
                text = "导入、导出和备份都只在本机操作；云端同步使用你自己的 WebDAV。",
                style = MaterialTheme.typography.bodyMedium,
                color = Fen.colors.inkSoft,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        item { SectionLabel("数据", modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) }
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

        item { Spacer(Modifier.height(8.dp)) }
    }
}
