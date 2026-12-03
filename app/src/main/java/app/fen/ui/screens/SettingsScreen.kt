package app.fen.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fen.BuildConfig
import app.fen.ui.components.DotBadge
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenConfirmDialog
import app.fen.ui.components.FenRow
import app.fen.ui.components.FenSheet
import app.fen.ui.components.FenTopBar
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenAccent
import app.fen.ui.theme.FenSpacing
import app.fen.update.UpdateVersion

@Composable
fun SettingsScreen(
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenMcp: () -> Unit = {},
    onOpenStatsBoard: () -> Unit,
    onOpenData: () -> Unit,
    devUnlocked: Boolean,
    hasUpdate: Boolean,
    onOpenAbout: () -> Unit,
    onOpenImageImport: () -> Unit = {},
    showDebug: Boolean = false,
    onSeedDemo: () -> Unit = {},
    onClearData: () -> Unit = {},
) {
    var showThemeDialog by remember { mutableStateOf(false) }
    var showSeedConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = FenSpacing.screenH,
            end = FenSpacing.screenH,
            bottom = FenSpacing.screenBottom,
        ),
    ) {
        item { FenTopBar(title = "设置", onBack = onBack) }

        item { SectionLabel("账本", modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) }
        item {
            FenCard {
                Column {
                    FenRow(
                        title = "分类管理",
                        subtitle = "新增、编辑图标与颜色",
                        icon = Icons.Outlined.Category,
                        tint = FenAccent.amber,
                        onClick = onOpenCategories,
                    )
                    RowDivider()
                    FenRow(
                        title = "图片导入",
                        subtitle = "支持一次选择多张账单截图",
                        icon = Icons.Outlined.PhotoLibrary,
                        tint = FenAccent.blue,
                        onClick = onOpenImageImport,
                    )
                }
            }
        }

        item { SectionLabel("数据", modifier = Modifier.padding(top = FenSpacing.sectionTop, bottom = 8.dp)) }
        item {
            FenCard {
                FenRow(
                    title = "数据管理",
                    subtitle = "导入、导出、备份与云端同步",
                    icon = Icons.Outlined.FolderOpen,
                    tint = FenAccent.purple,
                    onClick = onOpenData,
                )
            }
        }

        item { SectionLabel("应用", modifier = Modifier.padding(top = FenSpacing.sectionTop, bottom = 8.dp)) }
        item {
            FenCard {
                Column {
                    FenRow(
                        title = "统计看板",
                        subtitle = "显示项、排序与明细选项",
                        icon = Icons.Outlined.Tune,
                        tint = FenAccent.blue,
                        onClick = onOpenStatsBoard,
                    )
                    RowDivider()
                    FenRow(
                        title = "主题",
                        subtitle = when (themeMode) {
                            1 -> "浅色"
                            2 -> "深色"
                            else -> "跟随系统"
                        },
                        icon = Icons.Outlined.DarkMode,
                        tint = FenAccent.gray,
                        onClick = { showThemeDialog = true },
                    )
                    RowDivider()
                    FenRow(
                        title = "本地 MCP",
                        subtitle = "让 AI 在你的局域网里读写账本",
                        icon = Icons.Outlined.Link,
                        tint = FenAccent.blue,
                        onClick = onOpenMcp,
                    )
                    RowDivider()
                    FenRow(
                        title = "关于",
                        subtitle = "Fen · 版本 ${UpdateVersion.normalize(BuildConfig.VERSION_NAME)}",
                        icon = Icons.Outlined.Info,
                        tint = FenAccent.red,
                        onClick = onOpenAbout,
                        trailing = {
                            if (hasUpdate) {
                                DotBadge()
                                Spacer(Modifier.size(8.dp))
                            }
                        },
                    )
                }
            }
        }

        if (showDebug && devUnlocked) {
            item { SectionLabel("开发", modifier = Modifier.padding(top = FenSpacing.sectionTop, bottom = 8.dp)) }
            item {
                FenCard {
                    Column {
                        FenRow(
                            title = "生成示例数据",
                            subtitle = "最近 6 个月 · 400 条",
                            icon = Icons.Outlined.BugReport,
                            tint = FenAccent.cyan,
                            onClick = { showSeedConfirm = true },
                        )
                        RowDivider()
                        FenRow(
                            title = "清空全部记录",
                            subtitle = "保留分类，仅删除流水",
                            icon = Icons.Outlined.Delete,
                            tint = FenAccent.red,
                            onClick = { showClearConfirm = true },
                        )
                    }
                }
            }
        }
    }

    if (showThemeDialog) {
        FenSheet(onDismiss = { showThemeDialog = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = "主题",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = FenSpacing.screenH, vertical = 12.dp),
                )
                listOf("跟随系统" to 0, "浅色" to 1, "深色" to 2).forEach { (label, mode) ->
                    FenRow(
                        title = label,
                        onClick = {
                            onThemeModeChange(mode)
                            showThemeDialog = false
                        },
                        showChevron = false,
                        trailing = {
                            if (themeMode == mode) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Fen.colors.link,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    if (showSeedConfirm) {
        FenConfirmDialog(
            icon = Icons.Outlined.Science,
            iconTint = FenAccent.blue,
            title = "生成示例数据？",
            message = "会插入约 400 条最近 6 个月的记录，用于验收界面与统计。",
            confirmText = "生成",
            onConfirm = {
                onSeedDemo()
                showSeedConfirm = false
            },
            onDismiss = { showSeedConfirm = false },
        )
    }

    if (showClearConfirm) {
        FenConfirmDialog(
            icon = Icons.Outlined.DeleteSweep,
            iconTint = Fen.colors.expense,
            title = "清空全部记录？",
            message = "只删除流水，分类会保留。此操作不可恢复。",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                onClearData()
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}
