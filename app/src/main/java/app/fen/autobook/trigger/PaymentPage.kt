package app.fen.autobook.trigger

data class PageLine(
    val text: String,
    val top: Int = 0,
    val left: Int = 0,
)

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
