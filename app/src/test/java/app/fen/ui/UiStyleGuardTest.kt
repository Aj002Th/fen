package app.fen.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 轻量静态守卫：防止 UI 层重新出现裸颜色、裸圆角、Material AlertDialog /
 * 直接使用 ModalBottomSheet。令牌和组件本身在 theme/ 与 FenSheet/FenButton 内实现。
 */
class UiStyleGuardTest {

    private val uiRoot: File = sequenceOf(
        File("src/main/java/app/fen/ui"),
        File("app/src/main/java/app/fen/ui"),
    ).firstOrNull { it.isDirectory }
        ?: error("找不到 ui 源码目录，工作目录：${File(".").absolutePath}")

    private val exempt = setOf(
        "theme/Color.kt",
        "theme/Theme.kt",
        "theme/Dimens.kt",
        "components/FenSheet.kt",
        "components/FenButton.kt",
        "icons/FenIcons.kt",
    )

    @Test
    fun `ui layer uses design tokens`() {
        val offenders = mutableListOf<String>()
        uiRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val relative = file.relativeTo(uiRoot).invariantSeparatorsPath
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
                    if (Regex("""\bIcons\.|MaterialSymbols\.""").containsMatchIn(line)) {
                        offenders += "$where  <- 图标请从 FenIcons 取，不要直接依赖图标库"
                    }
                }
            }
        assertTrue(
            "UI 样式守卫发现 ${offenders.size} 处违规：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
