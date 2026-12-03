package app.fen.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.fen.R
import app.fen.ui.components.DotBadge
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenInfoDialog
import app.fen.ui.components.FenRow
import app.fen.ui.components.FenTopBar
import app.fen.ui.components.IconBadge
import app.fen.ui.components.ImageBadge
import app.fen.ui.components.RowDivider
import app.fen.ui.theme.DeepInk
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenAccent
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.FenSpacing
import app.fen.update.UpdateUiState
import app.fen.update.UpdateVersion
import app.fen.update.aboutUpdateSubtitle
import app.fen.update.hasAvailableUpdate

private const val GITHUB_URL = "https://github.com/Aj002Th/fen"
internal const val DEV_UNLOCK_TAPS = 10

/** 连点图标第 10 次解锁开发选项。 */
internal fun shouldUnlockDev(taps: Int): Boolean = taps >= DEV_UNLOCK_TAPS

@Composable
fun AboutScreen(
    versionName: String,
    updateState: UpdateUiState,
    onBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    onUnlockDev: () -> Unit,
) {
    val context = LocalContext.current
    val version = UpdateVersion.normalize(versionName)
    var showPrivacy by remember { mutableStateOf(false) }
    var iconTaps by remember { mutableStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = FenSpacing.screenH,
            end = FenSpacing.screenH,
            bottom = FenSpacing.screenBottom,
        ),
    ) {
        item { FenTopBar(onBack = onBack) }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(FenRadius.card))
                        .background(DeepInk)
                        .border(
                            1.dp,
                            Fen.colors.inkFaint.copy(alpha = 0.35f),
                            RoundedCornerShape(FenRadius.card),
                        )
                        .clickable {
                            iconTaps += 1
                            if (shouldUnlockDev(iconTaps)) {
                                iconTaps = 0
                                onUnlockDev()
                                Toast.makeText(
                                    context,
                                    "已进入开发模式",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "Fen",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Fen",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Fen.colors.ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Version $version",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Fen.colors.inkSoft,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        item { Spacer(Modifier.height(26.dp)) }

        item {
            FenCard {
                Column {
                    FenRow(
                        title = "检查更新",
                        subtitle = aboutUpdateSubtitle(updateState),
                        onClick = onCheckUpdate,
                        leading = {
                            IconBadge(
                                icon = Icons.Outlined.SystemUpdate,
                                color = FenAccent.blue,
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                        },
                        trailing = {
                            if (hasAvailableUpdate(updateState)) {
                                DotBadge()
                                Spacer(Modifier.size(8.dp))
                            }
                        },
                    )
                    RowDivider(startInset = 64.dp)
                    FenRow(
                        title = "隐私说明",
                        subtitle = "数据如何保存、何时联网",
                        onClick = { showPrivacy = true },
                        leading = {
                            IconBadge(
                                icon = Icons.Outlined.Lock,
                                color = FenAccent.gray,
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                        },
                    )
                    RowDivider(startInset = 64.dp)
                    FenRow(
                        title = "GitHub",
                        subtitle = "github.com/Aj002Th/fen",
                        onClick = { openGithub(context) },
                        leading = {
                            ImageBadge(
                                painter = painterResource(R.drawable.ic_github),
                                color = FenAccent.github,
                                size = 36.dp,
                                iconSize = 18.dp,
                            )
                        },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(28.dp)) }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Apache License 2.0",
                    style = MaterialTheme.typography.bodySmall,
                    color = Fen.colors.inkFaint,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "数据默认只保存在本机；联网只用于检查更新和你开启的云端同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Fen.colors.inkSoft,
                )
            }
        }
    }

    if (showPrivacy) {
        FenInfoDialog(
            icon = Icons.Outlined.Lock,
            iconTint = FenAccent.blue,
            title = "隐私说明",
            message = "数据默认只保存在本机，没有账号。\n" +
                "联网只有两件事：检查更新（启动时最多每小时一次，或你点击检查更新时访问 GitHub 获取版本信息）；" +
                "以及你主动开启云端同步后，连接你填写的 WebDAV。\n" +
                "本地 MCP 只在你开启时，通过同一 WiFi 提供访问。\n" +
                "云端文件在上传前加密，同步密码与网盘密码只留在本机。",
            onDismiss = { showPrivacy = false },
            dismissText = "好的",
        )
    }
}

private fun openGithub(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        // 没有浏览器时静默失败
    }
}
