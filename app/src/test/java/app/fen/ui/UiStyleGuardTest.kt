package app.fen.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStyleGuardTest {

    private val sourceRoot: File = sequenceOf(
        File("src/main/java/app/fen"),
        File("app/src/main/java/app/fen"),
    ).firstOrNull { it.isDirectory }
        ?: error("找不到 app/fen 源码目录，工作目录：${File(".").absolutePath}")

    private val exempt = setOf(
        "ui/theme/Color.kt",
        "ui/theme/Theme.kt",
        "ui/theme/Dimens.kt",
        "ui/components/FenSheet.kt",
        "ui/components/FenButton.kt",
        "ui/components/FenTextField.kt",
        "ui/components/FenDragHandle.kt",
        "ui/icons/FenIcons.kt",
    )

    @Test
    fun `compose sources use design tokens`() {
        val offenders = mutableListOf<String>()
        sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val relative = file.relativeTo(sourceRoot).invariantSeparatorsPath
                if (relative in exempt) return@forEach
                file.readLines().forEachIndexed { index, line ->
                    val where = "$relative:${index + 1}: ${line.trim()}"
                    if (Regex("""Color\(0x|Color\.White|Color\.Black""").containsMatchIn(line)) {
                        offenders += "$where  <- 裸颜色，请用 Fen.colors / FenAccent / readableOn"
                    }
                    if (Regex("""RoundedCornerShape\(\s*\d""").containsMatchIn(line)) {
                        offenders += "$where  <- 裸圆角，请用 FenRadius"
                    }
                    if (line.contains("AlertDialog(")) {
                        offenders += "$where  <- 请用 FenDialog / FenConfirmDialog / FenInfoDialog"
                    }
                    if (line.contains("ModalBottomSheet(")) {
                        offenders += "$where  <- 请用 FenSheet"
                    }
                    if (line.contains("OutlinedTextField(")) {
                        offenders += "$where  <- 请用 FenTextField"
                    }
                    if (Regex("""\b(Button|TextButton|Checkbox)\(""").containsMatchIn(line)) {
                        offenders += "$where  <- 请用 FenButton / FenTextAction / FenSwitch"
                    }
                    if (line.contains("FenIcons.DragIndicator")) {
                        offenders += "$where  <- 可排序列表请用 FenDragHandle"
                    }
                    if (Regex("""\bIcons\.|MaterialSymbols\.""").containsMatchIn(line)) {
                        offenders += "$where  <- 图标请从 FenIcons 取，不要直接依赖图标库"
                    }
                }
            }
        assertTrue(
            "样式守卫发现 ${offenders.size} 处违规：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
