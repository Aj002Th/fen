package app.fen.ui.components

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.fen.ui.theme.Fen

/** 统一 Switch 配色：浅色主题白 thumb 黑轨，深色主题深 thumb 亮轨。 */
@Composable
fun FenSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Fen.colors.onInk,
            checkedTrackColor = Fen.colors.ink,
            checkedBorderColor = Fen.colors.ink,
            uncheckedThumbColor = Fen.colors.inkFaint,
            uncheckedTrackColor = Fen.colors.surfaceMuted,
            uncheckedBorderColor = Fen.colors.inkFaint,
        ),
    )
}
