package app.fen.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.fen.ui.icons.FenIcons
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FenComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun buttonClickIsDelivered() {
        var clicked = false
        compose.setContent {
            FenTheme {
                FenButton("保存", onClick = { clicked = true })
            }
        }

        compose.onNodeWithText("保存").performClick()

        assertTrue(clicked)
    }

    @Test
    fun disabledButtonDoesNotClick() {
        var clicked = false
        compose.setContent {
            FenTheme {
                FenButton("保存", enabled = false, onClick = { clicked = true })
            }
        }

        compose.onNodeWithText("保存").performClick()

        assertFalse(clicked)
    }

    @Test
    fun textFieldUpdatesValue() {
        var value by mutableStateOf("")
        compose.setContent {
            FenTheme {
                FenTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "备注",
                )
            }
        }

        compose.onNode(hasSetTextAction()).performTextInput("午饭")

        assertEquals("午饭", value)
    }

    @Test
    fun switchToggles() {
        var checked by mutableStateOf(false)
        compose.setContent {
            FenTheme {
                FenSwitch(checked = checked, onCheckedChange = { checked = it })
            }
        }

        compose.onNode(isToggleable()).performClick()

        assertTrue(checked)
    }

    @Test
    fun confirmDialogCallsConfirm() {
        var confirmed by mutableStateOf(false)
        compose.setContent {
            FenTheme {
                if (!confirmed) {
                    FenConfirmDialog(
                        icon = FenIcons.Delete,
                        iconTint = Fen.colors.expense,
                        title = "删除这笔记录？",
                        message = "删除后无法恢复。",
                        confirmText = "删除",
                        destructive = true,
                        onConfirm = { confirmed = true },
                        onDismiss = {},
                    )
                }
            }
        }

        compose.onNodeWithText("删除").performClick()

        assertTrue(confirmed)
    }
}
