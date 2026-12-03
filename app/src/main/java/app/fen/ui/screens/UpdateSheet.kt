package app.fen.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.fen.update.UpdatePhase
import app.fen.update.UpdateUiState
import app.fen.ui.components.FenButton
import app.fen.ui.components.FenSheet
import app.fen.ui.components.FenTextAction
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenSpacing

@Composable
fun UpdateSheet(
    state: UpdateUiState,
    isDevBuild: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenPermission: () -> Unit,
    onResumeAfterPermission: () -> Unit,
    onRecheck: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var leftApp = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> leftApp = true
                Lifecycle.Event.ON_RESUME -> if (leftApp) {
                    leftApp = false
                    onResumeAfterPermission()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FenSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FenSpacing.screenH)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = "检查更新",
                style = MaterialTheme.typography.titleLarge,
                color = Fen.colors.ink,
            )
            Spacer(Modifier.height(12.dp))

            when (state.phase) {
                UpdatePhase.Idle, UpdatePhase.Checking -> {
                    UpdateProgress()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "正在检查…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                    )
                }

                UpdatePhase.UpToDate -> {
                    Text(
                        text = "已是最新版本 ${state.currentVersion}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Fen.colors.ink,
                    )
                    Spacer(Modifier.height(10.dp))
                    FenTextAction("重新检查", onRecheck)
                }

                UpdatePhase.Available -> {
                    if (state.stale) {
                        Text(
                            text = "刷新失败，显示的是上次结果",
                            style = MaterialTheme.typography.bodySmall,
                            color = Fen.colors.inkSoft,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        text = "新版本 ${state.release?.version.orEmpty()}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Fen.colors.ink,
                    )
                    state.release?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Fen.colors.inkSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                    if (isDevBuild) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "开发版无法安装正式版安装包（包名与签名不同）",
                            style = MaterialTheme.typography.bodySmall,
                            color = Fen.colors.inkFaint,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    FenButton("下载并安装", onDownload, modifier = Modifier.fillMaxWidth())
                }

                UpdatePhase.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Fen.colors.ink,
                        trackColor = Fen.colors.surfaceMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "正在下载 ${percentOf(state.progress)}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Fen.colors.inkSoft,
                        )
                        FenTextAction("取消", onCancel)
                    }
                }

                UpdatePhase.Verifying -> {
                    UpdateProgress()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "正在校验安装包…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                    )
                }

                UpdatePhase.Installing -> {
                    Text(
                        text = "正在打开系统安装器…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                    )
                }

                UpdatePhase.NeedPermission -> {
                    Text(
                        text = "需要允许 Fen 安装应用，授权后会自动继续",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                    )
                    Spacer(Modifier.height(16.dp))
                    FenButton("去授权", onOpenPermission, modifier = Modifier.fillMaxWidth())
                }

                UpdatePhase.Error -> {
                    Text(
                        text = state.error ?: "检查更新失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.expense,
                    )
                    Spacer(Modifier.height(16.dp))
                    FenButton("重试", onRetry, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun UpdateProgress() {
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth(),
        color = Fen.colors.ink,
        trackColor = Fen.colors.surfaceMuted,
    )
}

private fun percentOf(progress: Float?): Int = ((progress ?: 0f) * 100f).toInt()
