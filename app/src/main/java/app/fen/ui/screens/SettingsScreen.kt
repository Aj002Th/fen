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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.fen.BuildConfig
import app.fen.autobook.trigger.AutoPopupSettings
import app.fen.ui.components.DotBadge
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenConfirmDialog
import app.fen.ui.components.FenRow
import app.fen.ui.components.FenSheet
import app.fen.ui.components.FenSwitch
import app.fen.ui.components.FenTopBar
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenAccent
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.FenSpacing
import app.fen.update.UpdateVersion
import app.fen.ui.icons.FenIcons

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
    autoPopupEnabled: Boolean = false,
    onAutoPopupEnabledChange: (Boolean) -> Unit = {},
    showDebug: Boolean = false,
    onSeedDemo: () -> Unit = {},
    onClearData: () -> Unit = {},
) {
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }
    var showAutoPopupSheet by remember { mutableStateOf(false) }
    var showSeedConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    fun changeAutoPopup(checked: Boolean) {
        onAutoPopupEnabledChange(checked)
        if (
            checked &&
            (!AutoPopupSettings.isAccessibilityEnabled(context) ||
                !AutoPopupSettings.canDrawOverlays(context))
        ) {
            showAutoPopupSheet = true
        }
    }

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
                        subtitle = "编辑图标与颜色",
                        icon = FenIcons.Category,
                        tint = FenAccent.amber,
                        onClick = onOpenCategories,
                    )
                    RowDivider()
                    FenRow(
                        title = "图片导入",
                        subtitle = "批量导入账单截图",
                        icon = FenIcons.PhotoLibrary,
                        tint = FenAccent.blue,
                        onClick = onOpenImageImport,
                    )
                    RowDivider()
                    FenRow(
                        title = "支付后弹窗",
                        subtitle = "支付完成时浮窗记一笔",
                        icon = FenIcons.Payments,
                        tint = FenAccent.green,
                        onClick = { showAutoPopupSheet = true },
                        trailing = {
                            Text(
                                text = if (autoPopupEnabled) "已开启" else "已关闭",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Fen.colors.inkSoft,
                            )
                        },
                    )
                }
            }
        }

        item { SectionLabel("数据", modifier = Modifier.padding(top = FenSpacing.sectionTop, bottom = 8.dp)) }
        item {
            FenCard {
                FenRow(
                    title = "数据管理",
                    subtitle = "导入、导出、备份与同步",
                    icon = FenIcons.FolderOpen,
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
                        subtitle = "显示项、排序与明细",
                        icon = FenIcons.Tune,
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
                        icon = FenIcons.DarkMode,
                        tint = FenAccent.gray,
                        onClick = { showThemeDialog = true },
                    )
                    RowDivider()
                    FenRow(
                        title = "本地 MCP",
                        subtitle = "在局域网读写账本",
                        icon = FenIcons.Link,
                        tint = FenAccent.blue,
                        onClick = onOpenMcp,
                    )
                    RowDivider()
                    FenRow(
                        title = "关于",
                        subtitle = "Fen · 版本 ${UpdateVersion.normalize(BuildConfig.VERSION_NAME)}",
                        icon = FenIcons.Info,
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
                            icon = FenIcons.BugReport,
                            tint = FenAccent.cyan,
                            onClick = { showSeedConfirm = true },
                        )
                        RowDivider()
                        FenRow(
                            title = "清空全部记录",
                            subtitle = "保留分类，仅删除流水",
                            icon = FenIcons.Delete,
                            tint = FenAccent.red,
                            onClick = { showClearConfirm = true },
                        )
                        RowDivider()
                        FenRow(
                            title = "测试记账浮窗",
                            subtitle = "不支付也能预览弹层",
                            icon = FenIcons.AutoAwesome,
                            tint = FenAccent.green,
                            onClick = {
                                AutoPopupSettings.startOverlay(context, "测试浮窗", force = true)
                            },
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
                                    imageVector = FenIcons.Check,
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

    if (showAutoPopupSheet) {
        val lifecycleOwner = LocalLifecycleOwner.current
        var permissionTick by remember { mutableIntStateOf(0) }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) permissionTick++
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val accessibilityEnabled = remember(permissionTick) {
            AutoPopupSettings.isAccessibilityEnabled(context)
        }
        val overlayAllowed = remember(permissionTick) {
            AutoPopupSettings.canDrawOverlays(context)
        }
        FenSheet(onDismiss = { showAutoPopupSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FenSpacing.screenH)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = "支付后弹窗",
                    style = MaterialTheme.typography.titleLarge,
                    color = Fen.colors.ink,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Text(
                    text = "支付完成时浮窗记一笔，不会打开 Fen。金额、分类、备注都由你手动填写。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Fen.colors.inkSoft,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "支持微信、支付宝、招商银行、云闪付、京东、美团、拼多多、淘宝/天猫、抖音、数字人民币的支付结果页和账单详情页。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Fen.colors.inkFaint,
                )
                Spacer(Modifier.height(16.dp))
                FenCard(radius = FenRadius.tile) {
                    Column {
                        FenRow(
                            title = "启用支付后弹窗",
                            subtitle = if (autoPopupEnabled) "已开启" else "已关闭",
                            trailing = {
                                FenSwitch(
                                    checked = autoPopupEnabled,
                                    onCheckedChange = ::changeAutoPopup,
                                )
                            },
                        )
                        RowDivider()
                        FenRow(
                            title = "无障碍服务",
                            subtitle = if (accessibilityEnabled) "已开启" else "未开启，点此去设置",
                            icon = FenIcons.Visibility,
                            tint = FenAccent.blue,
                            onClick = {
                                AutoPopupSettings.openAccessibilitySettings(context)
                            },
                        )
                        RowDivider()
                        FenRow(
                            title = "悬浮窗权限",
                            subtitle = if (overlayAllowed) "已授权" else "未授权，点此去授权",
                            icon = FenIcons.PhoneAndroid,
                            tint = FenAccent.purple,
                            onClick = { AutoPopupSettings.openOverlaySettings(context) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "需要同时开启无障碍服务和悬浮窗权限。无障碍只用来读取当前页面的文字，判断是否支付完成，不会自动记账或上传内容。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Fen.colors.inkFaint,
                )
            }
        }
    }

    if (showSeedConfirm) {
        FenConfirmDialog(
            icon = FenIcons.Science,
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
            icon = FenIcons.DeleteSweep,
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
