package app.fen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.fen.ui.theme.Fen

/**
 * Fen 风格的确认框：白卡片、28dp 圆角、顶部彩色图标、整宽主按钮，取消在下方。
 */
@Composable
fun FenConfirmDialog(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "取消",
) {
    FenDialogFrame(
        icon = icon,
        iconTint = iconTint,
        title = title,
        message = message,
        onDismiss = onDismiss,
    ) {
        Button(
            onClick = onConfirm,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Fen.colors.ink,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(confirmText, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            Text(
                dismissText,
                style = MaterialTheme.typography.titleMedium,
                color = Fen.colors.inkSoft,
            )
        }
    }
}

/** 只有一条「知道了」的信息弹窗，和确认框同一套视觉。 */
@Composable
fun FenInfoDialog(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    message: String,
    onDismiss: () -> Unit,
    dismissText: String = "知道了",
    onTitleClick: (() -> Unit)? = null,
) {
    FenDialogFrame(
        icon = icon,
        iconTint = iconTint,
        title = title,
        message = message,
        onTitleClick = onTitleClick,
        onDismiss = onDismiss,
    ) {
        Button(
            onClick = onDismiss,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Fen.colors.ink,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(dismissText, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun FenDialogFrame(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Fen.colors.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Fen.colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = if (onTitleClick != null) {
                        Modifier.clickable(onClick = onTitleClick)
                    } else {
                        Modifier
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Fen.colors.inkSoft,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(24.dp))
                actions()
            }
        }
    }
}
