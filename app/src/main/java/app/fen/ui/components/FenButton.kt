package app.fen.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.FenSize
import app.fen.ui.theme.readableOn

enum class FenButtonTone { Primary, Secondary, Destructive, SecondaryDanger }

enum class FenTextTone { Neutral, Strong, Link, Danger }

/**
 * 统一主按钮：52dp 高、16dp 圆角、整宽由调用方决定。
 * Primary = ink / Secondary = muted / Destructive = expense。
 */
@Composable
fun FenButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: FenButtonTone = FenButtonTone.Primary,
    height: Dp = FenSize.action,
    icon: ImageVector? = null,
) {
    val container = when {
        !enabled -> Fen.colors.surfaceMuted
        tone == FenButtonTone.Primary -> Fen.colors.ink
        tone == FenButtonTone.Secondary || tone == FenButtonTone.SecondaryDanger ->
            Fen.colors.surfaceMuted
        else -> Fen.colors.expense
    }
    val content = when {
        !enabled -> Fen.colors.inkFaint
        tone == FenButtonTone.Primary -> Fen.colors.onInk
        tone == FenButtonTone.Secondary -> Fen.colors.ink
        tone == FenButtonTone.SecondaryDanger -> Fen.colors.expense
        else -> readableOn(Fen.colors.expense)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(FenRadius.tile),
        color = container,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 统一次要文字按钮：中性/强调/链接/危险。 */
@Composable
fun FenTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: FenTextTone = FenTextTone.Neutral,
) {
    val color = when (tone) {
        FenTextTone.Neutral -> Fen.colors.inkSoft
        FenTextTone.Strong -> Fen.colors.ink
        FenTextTone.Link -> Fen.colors.link
        FenTextTone.Danger -> Fen.colors.expense
    }
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = color,
            disabledContentColor = Fen.colors.inkFaint,
        ),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = color)
    }
}
