package app.fen.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fen.data.sync.CloudSyncState
import app.fen.data.sync.WebDavConfig
import app.fen.ui.CloudProbe
import app.fen.ui.components.CircleAction
import app.fen.ui.components.DataRow
import app.fen.ui.components.FenConfirmDialog
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.theme.Fen
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ErrorColor = Color(0xFFF2583E)

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onRestore: () -> Unit,
    cloudState: CloudSyncState,
    cloudProbe: CloudProbe,
    cloudEnableError: String?,
    onCheckCloud: (WebDavConfig, String) -> Unit,
    onCreateCloudDirectory: (WebDavConfig, String) -> Unit,
    onResetCloudProbe: () -> Unit,
    onClearCloudError: () -> Unit,
    onEnableCloud: (WebDavConfig, String, String) -> Unit,
    onDisableCloud: () -> Unit,
    onSyncNow: () -> Unit,
    onForceUpload: () -> Unit,
    onUseRemote: () -> Unit,
) {
    val jsonExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(onExportBackup) }

    var showConfig by remember { mutableStateOf(false) }
    var showDisableConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(cloudState.enabled, cloudState.connecting, cloudEnableError) {
        if (showConfig && cloudState.enabled && !cloudState.connecting && cloudEnableError == null) {
            showConfig = false
            onResetCloudProbe()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleAction(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    tint = Fen.colors.ink,
                )
                Spacer(Modifier.size(10.dp))
                Text("备份", style = MaterialTheme.typography.headlineLarge)
            }
        }

        item { SectionLabel("完整备份（JSON）", modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) }
        item {
            Surface(shape = RoundedCornerShape(22.dp), color = Fen.colors.surface, modifier = Modifier.fillMaxWidth()) {
                Column {
                    DataRow(
                        title = "导出完整备份",
                        subtitle = "保留分类图标、颜色、id 与精确时间",
                        icon = Icons.Outlined.Upload,
                        tint = Color(0xFF17A467),
                        onClick = { jsonExport.launch(stamped("fen-backup", "json")) },
                    )
                    RowDivider(startInset = 64.dp)
                    DataRow(
                        title = "恢复完整备份",
                        subtitle = "从 JSON 还原（会覆盖当前全部数据）",
                        icon = Icons.Outlined.Restore,
                        tint = Color(0xFF8B6CF2),
                        onClick = onRestore,
                    )
                }
            }
        }

        item { SectionLabel("云端同步", modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)) }
        item {
            Surface(shape = RoundedCornerShape(22.dp), color = Fen.colors.surface, modifier = Modifier.fillMaxWidth()) {
                Column {
                    when {
                        cloudState.connecting -> CloudConnectingRow()
                        !cloudState.enabled -> DataRow(
                            title = "开启云端同步",
                            subtitle = "用你自己的 WebDAV 存一份加密账本",
                            icon = Icons.Outlined.CloudUpload,
                            tint = Color(0xFF3E8BF2),
                            onClick = { showConfig = true },
                        )
                        else -> {
                            DataRow(
                                title = "立即同步",
                                subtitle = cloudStatusText(cloudState),
                                icon = Icons.Outlined.Sync,
                                tint = Color(0xFF3E8BF2),
                                onClick = onSyncNow,
                            )
                            RowDivider(startInset = 64.dp)
                            DataRow(
                                title = "关闭云端同步",
                                subtitle = "本机账本保留，不再上传",
                                icon = Icons.Outlined.CloudOff,
                                tint = Color(0xFFF2583E),
                                onClick = { showDisableConfirm = true },
                            )
                        }
                    }
                }
            }
        }

        cloudState.blocked?.let { blocked ->
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Fen.colors.surface,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Outlined.Cloud,
                                contentDescription = null,
                                tint = Color(0xFFF2A93E),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("这次会少掉很多账", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "相对云端少掉 ${blocked.transactions} 笔流水、${blocked.categories} 个分类。" +
                                "确认是真的再上传，或者改用云端那份。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Fen.colors.inkSoft,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onUseRemote) { Text("改用云端") }
                            TextButton(onClick = onForceUpload) { Text("仍要上传") }
                        }
                    }
                }
            }
        }
    }

    if (showConfig) {
        CloudConfigSheet(
            probe = cloudProbe,
            connecting = cloudState.connecting,
            enableError = cloudEnableError,
            onCheck = onCheckCloud,
            onCreateDirectory = onCreateCloudDirectory,
            onReset = {
                onResetCloudProbe()
                onClearCloudError()
            },
            onEnable = onEnableCloud,
            onDismiss = {
                showConfig = false
                onResetCloudProbe()
                onClearCloudError()
            },
        )
    }

    if (showDisableConfirm) {
        FenConfirmDialog(
            icon = Icons.Outlined.CloudOff,
            iconTint = Color(0xFFF2583E),
            title = "关闭云端同步？",
            message = "本机账本仍然保留，云端那份也不会被删除；但不再自动上传，下次开启需要重新输入同步密码。",
            confirmText = "关闭同步",
            onConfirm = {
                showDisableConfirm = false
                onDisableCloud()
            },
            onDismiss = { showDisableConfirm = false },
        )
    }
}

@Composable
private fun PasswordVisibility(
    visible: Boolean,
    onToggle: () -> Unit,
) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            contentDescription = if (visible) "隐藏密码" else "显示密码",
            tint = Fen.colors.inkSoft,
        )
    }
}

@Composable
private fun CloudConnectingRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = Color(0xFF3E8BF2),
        )
        Spacer(Modifier.size(14.dp))
        Column {
            Text("正在连接云端…", style = MaterialTheme.typography.titleMedium)
            Text(
                "检查目录并准备第一次同步",
                style = MaterialTheme.typography.bodyMedium,
                color = Fen.colors.inkSoft,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudConfigSheet(
    probe: CloudProbe,
    connecting: Boolean,
    enableError: String?,
    onCheck: (WebDavConfig, String) -> Unit,
    onCreateDirectory: (WebDavConfig, String) -> Unit,
    onReset: () -> Unit,
    onEnable: (WebDavConfig, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var endpoint by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var syncPassword by rememberSaveable { mutableStateOf("") }
    var syncPasswordConfirm by rememberSaveable { mutableStateOf("") }
    var allowInsecure by rememberSaveable { mutableStateOf(false) }
    var showWebDavPassword by rememberSaveable { mutableStateOf(false) }
    var showSyncPassword by rememberSaveable { mutableStateOf(false) }
    var showSyncConfirm by rememberSaveable { mutableStateOf(false) }
    var showCreateConfirm by rememberSaveable { mutableStateOf(false) }

    fun edited() = onReset()

    val config = WebDavConfig(
        endpoint = endpoint.trim(),
        username = username.trim(),
        allowInsecure = allowInsecure,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Fen.colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("云端同步", style = MaterialTheme.typography.titleLarge)
            Text(
                "账本在上传前加密，网盘上看不到内容。",
                style = MaterialTheme.typography.bodyMedium,
                color = Fen.colors.inkSoft,
            )

            OutlinedTextField(
                value = endpoint,
                onValueChange = {
                    endpoint = it
                    edited()
                },
                label = { Text("WebDAV 目录") },
                placeholder = { Text("https://dav.example.com/fen") },
                supportingText = { Text("目录需要可写；不存在时可以在这里创建。") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    edited()
                },
                label = { Text("用户名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    edited()
                },
                label = { Text("密码") },
                singleLine = true,
                visualTransformation = if (showWebDavPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    PasswordVisibility(
                        visible = showWebDavPassword,
                        onToggle = { showWebDavPassword = !showWebDavPassword },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = allowInsecure,
                    onCheckedChange = {
                        allowInsecure = it
                        edited()
                    },
                )
                Text("允许 HTTP（不推荐）", style = MaterialTheme.typography.bodyMedium)
            }

            when (probe) {
                CloudProbe.Checking -> CloudStatusCard(
                    tint = Fen.colors.link,
                    title = "正在检查目录…",
                    message = "确认目录存在、可写，顺便看看云端有没有账本。",
                    loading = true,
                )
                CloudProbe.Creating -> CloudStatusCard(
                    icon = Icons.Outlined.CreateNewFolder,
                    tint = Fen.colors.link,
                    title = "正在创建目录…",
                    message = "正在网盘里逐级建文件夹，上一层会先建好。",
                    detail = endpoint.trim(),
                    loading = true,
                )
                CloudProbe.Missing -> CloudStatusCard(
                    icon = Icons.Outlined.CreateNewFolder,
                    tint = Color(0xFFF2A93E),
                    title = "目录不存在",
                    message = "点下面的按钮就在网盘里逐级创建这个文件夹，只建文件夹，不会上传账本。" +
                        "也可以先去网盘建好再检查。",
                    detail = endpoint.trim(),
                )
                is CloudProbe.Failed -> CloudStatusCard(
                    icon = Icons.Outlined.ErrorOutline,
                    tint = ErrorColor,
                    title = "操作失败",
                    message = probe.message,
                )
                is CloudProbe.Ready -> {
                    if (probe.justCreated) {
                        CloudStatusCard(
                            icon = Icons.Outlined.CheckCircle,
                            tint = Color(0xFF17A467),
                            title = "目录已创建",
                            message = "云端还没有账本，设置一个同步密码就能开始上传。",
                            detail = endpoint.trim(),
                        )
                    } else if (probe.hasRemote) {
                        CloudStatusCard(
                            icon = Icons.Outlined.Cloud,
                            tint = Fen.colors.link,
                            title = "云端已有账本",
                            message = "目录可写。请输入原来的同步密码来打开它。",
                        )
                    } else {
                        CloudStatusCard(
                            icon = Icons.Outlined.CheckCircle,
                            tint = Color(0xFF17A467),
                            title = "目录可写",
                            message = "云端还没有账本，设置一个同步密码就能开始上传。",
                        )
                    }
                    OutlinedTextField(
                        value = syncPassword,
                        onValueChange = { syncPassword = it },
                        label = { Text(if (probe.hasRemote) "原同步密码" else "同步密码") },
                        supportingText = { Text("换手机时要用它打开云端账本，丢了打不开") },
                        singleLine = true,
                        visualTransformation = if (showSyncPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            PasswordVisibility(
                                visible = showSyncPassword,
                                onToggle = { showSyncPassword = !showSyncPassword },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!probe.hasRemote) {
                        OutlinedTextField(
                            value = syncPasswordConfirm,
                            onValueChange = { syncPasswordConfirm = it },
                            label = { Text("再输一次同步密码") },
                            isError = syncPasswordConfirm.isNotEmpty() &&
                                syncPasswordConfirm != syncPassword,
                            supportingText = {
                                if (syncPasswordConfirm.isNotEmpty() &&
                                    syncPasswordConfirm != syncPassword
                                ) {
                                    Text("两次输入的同步密码不一样")
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (showSyncConfirm) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                PasswordVisibility(
                                    visible = showSyncConfirm,
                                    onToggle = { showSyncConfirm = !showSyncConfirm },
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                CloudProbe.Idle -> Unit
            }

            enableError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ErrorColor,
                )
            }

            when {
                probe is CloudProbe.Ready && probe.hasRemote -> Button(
                    onClick = { onEnable(config, password, syncPassword) },
                    enabled = !connecting && syncPassword.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (connecting) "正在连接…" else "开启并下载")
                }
                probe is CloudProbe.Ready -> Button(
                    onClick = { onEnable(config, password, syncPassword) },
                    enabled = !connecting &&
                        syncPassword.isNotEmpty() &&
                        syncPassword == syncPasswordConfirm,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (connecting) "正在连接…" else "开启并上传")
                }
                probe is CloudProbe.Missing -> Button(
                    onClick = { showCreateConfirm = true },
                    enabled = !connecting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("创建这个目录")
                }
                else -> Button(
                    onClick = { onCheck(config, password) },
                    enabled = !connecting &&
                        probe !is CloudProbe.Checking &&
                        probe !is CloudProbe.Creating &&
                        endpoint.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            probe is CloudProbe.Creating -> "正在创建目录…"
                            probe is CloudProbe.Checking -> "正在检查…"
                            else -> "检查目录"
                        }
                    )
                }
            }
        }
    }

    if (showCreateConfirm) {
        FenConfirmDialog(
            icon = Icons.Outlined.CreateNewFolder,
            iconTint = Color(0xFFF2A93E),
            title = "在网盘中创建目录？",
            message = "会在网盘里逐级创建：\n\n${endpoint.trim()}\n\n" +
                "只创建文件夹，不会上传账本。创建完还要设置同步密码才会开始同步。",
            confirmText = "创建目录",
            onConfirm = {
                showCreateConfirm = false
                onCreateDirectory(config, password)
            },
            onDismiss = { showCreateConfirm = false },
        )
    }
}

/** 检查 / 创建目录的结果卡片：图标 + 标题 + 说明，必要时带上要操作的地址。 */
@Composable
private fun CloudStatusCard(
    tint: Color,
    title: String,
    message: String,
    icon: ImageVector? = null,
    detail: String? = null,
    loading: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = if (Fen.colors.isDark) 0.16f else 0.09f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = tint,
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.size(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Fen.colors.ink)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = Fen.colors.inkSoft)
                if (detail != null) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = Fen.colors.inkSoft,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun cloudStatusText(state: CloudSyncState): String {
    if (state.syncing) return "正在同步…"
    state.error?.let { return it }
    val time = formatSyncTime(state.lastSyncAt)
    state.lastMessage?.let { return "$it · $time" }
    return "已开启 · $time"
}

private fun formatSyncTime(millis: Long): String {
    if (millis <= 0L) return "还没同步过"
    return DateTimeFormatter.ofPattern("MM-dd HH:mm")
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

private fun stamped(prefix: String, extension: String): String {
    val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
    return "$prefix-$now.$extension"
}
