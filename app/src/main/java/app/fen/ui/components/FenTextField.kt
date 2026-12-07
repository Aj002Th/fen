package app.fen.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius

/** 统一输入框：field 14dp 圆角、Fen 颜色、错误态和 supporting text 一致。 */
@Composable
fun FenTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        placeholder = placeholder?.let { text ->
            {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Fen.colors.inkFaint,
                )
            }
        },
        supportingText = supportingText?.let { text ->
            {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) Fen.colors.expense else Fen.colors.inkSoft,
                )
            }
        },
        isError = isError,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        shape = RoundedCornerShape(FenRadius.field),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Fen.colors.ink,
            unfocusedBorderColor = Fen.colors.divider,
            focusedLabelColor = Fen.colors.inkSoft,
            unfocusedLabelColor = Fen.colors.inkSoft,
            cursorColor = Fen.colors.ink,
            focusedContainerColor = Fen.colors.surface,
            unfocusedContainerColor = Fen.colors.surface,
            errorBorderColor = Fen.colors.expense,
            errorLabelColor = Fen.colors.expense,
        ),
    )
}
