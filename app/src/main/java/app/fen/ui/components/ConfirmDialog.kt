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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius
import app.fen.util.fenConfirmHaptic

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
    destructive: Boolean = false,
) {
    val view = LocalView.current
    FenDialog(
        icon = icon,
        iconTint = iconTint,
        title = title,
        message = message,
        onDismiss = onDismiss,
        actions = {
            FenButton(
                text = confirmText,
                onClick = {
                    view.fenConfirmHaptic()
                    onConfirm()
                },
                modifier = Modifier.fillMaxWidth(),
                tone = if (destructive) FenButtonTone.Destructive else FenButtonTone.Primary,
                height = 48.dp,
            )
            Spacer(Modifier.height(6.dp))
            FenTextAction(
                text = dismissText,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                tone = FenTextTone.Neutral,
            )
        },
    )
}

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
    FenDialog(
        icon = icon,
        iconTint = iconTint,
        title = title,
        message = message,
        onTitleClick = onTitleClick,
        onDismiss = onDismiss,
        actions = {
            FenButton(
                text = dismissText,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        },
    )
}

@Composable
fun FenDialog(
    onDismiss: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = Fen.colors.inkSoft,
    title: String? = null,
    message: String? = null,
    onTitleClick: (() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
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
            shape = RoundedCornerShape(FenRadius.sheet),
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
                if (icon != null) {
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
                }

                if (title != null) {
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
                }
                if (message != null) {
                    if (title != null) Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fen.colors.inkSoft,
                        textAlign = TextAlign.Center,
                    )
                }

                if (content != null) {
                    Spacer(Modifier.height(16.dp))
                    content()
                }

                Spacer(Modifier.height(24.dp))
                actions()
            }
        }
    }
}
