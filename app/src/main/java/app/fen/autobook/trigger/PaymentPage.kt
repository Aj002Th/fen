package app.fen.autobook.trigger

/** 一行页面文字及其屏幕位置，用来按视觉顺序还原页面。 */
data class PageLine(
    val text: String,
    val top: Int = 0,
    val left: Int = 0,
)

/** 一次页面快照：包名、Activity、按从上到下排序的文字行。 */
data class PageContext(
    val packageName: String,
    val windowClass: String?,
    val lines: List<String>,
) {
    val size: Int get() = lines.size

    fun contains(text: String): Boolean = lines.any { it.contains(text) }

    fun containsAny(vararg texts: String): Boolean = texts.any { contains(it) }

    fun containsAll(vararg texts: String): Boolean = texts.all { contains(it) }

    fun exact(text: String): Boolean = lines.any { it == text }

    fun exactAny(vararg texts: String): Boolean = texts.any { exact(it) }

    fun last(): String? = lines.lastOrNull()

    fun lastIsAmount(): Boolean {
        val line = last() ?: return false
        return AMOUNT_LINE_REGEX.matches(line) || line.contains("¥") || line.contains("￥")
    }

    fun hasAmountText(): Boolean =
        lines.any { AMOUNT_TEXT_REGEX.containsMatchIn(it) }

    /** 页面里出现的金额，统一成纯数字，用来识别“同一笔支付”的后续账单页。 */
    fun amountTokens(): Set<String> = lines.flatMap { line ->
        AMOUNT_TEXT_REGEX.findAll(line)
            .map { it.value.replace(Regex("[^0-9.]"), "") }
            .filter { it.isNotBlank() }
            .toList()
    }.toSet()

    companion object {
        val AMOUNT_TEXT_REGEX = Regex(
            """[¥￥]\s*\d[\d,]*(?:\.\d{1,2})?|\d[\d,]*(?:\.\d{1,2})?\s*元""",
        )
        val AMOUNT_LINE_REGEX = Regex(
            """^[+\-]?\s*[¥￥]?\s*\d{1,7}(?:,\d{3})*(?:\.\d{1,2})?\s*(?:元)?$""",
        )
    }
}

object PageText {

    fun normalize(raw: CharSequence): String = raw.toString()
        .replace('\u00A0', ' ')
        .replace('\u3000', ' ')
        .replace('：', ':')
        .replace(Regex("\\s+"), " ")
        .trim()

    /**
     * 按屏幕位置从上到下、从左到右排序；同一位置只保留一次。
     * 微信/支付宝的账单页标签和值经常是不同节点，视觉顺序比 DFS 顺序更接近 iCost 的页面行。
     */
    fun fromLines(lines: List<PageLine>): List<String> {
        val sorted = lines
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy<PageLine> { it.top }.thenBy { it.left })
        val out = LinkedHashSet<String>()
        sorted.forEach { line ->
            val normalized = normalize(line.text)
            if (normalized.isNotEmpty()) out += normalized
        }
        return out.toList().take(240)
    }
}
