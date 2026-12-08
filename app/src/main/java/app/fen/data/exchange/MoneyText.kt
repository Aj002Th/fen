package app.fen.data.exchange

fun parseMoneyToMinor(raw: String): Long? {
    var text = raw.trim()
    if (text.isEmpty()) return null
    text = text
        .replace("\u00A0", "")
        .replace("\u3000", "")
        .replace(" ", "")
        .replace(",", "")
        .replace("，", "")
        .replace("￥", "")
        .replace("¥", "")
        .replace("元", "")
    if (text.isEmpty()) return null

    var negative = false
    if (text.startsWith("(") && text.endsWith(")") && text.length > 2) {
        negative = true
        text = text.substring(1, text.length - 1)
    }
    if (text.startsWith("-") || text.startsWith("−")) {
        negative = !negative
        text = text.substring(1)
    } else if (text.startsWith("+")) {
        text = text.substring(1)
    }
    if (text.isEmpty()) return null

    val parts = text.split(".")
    if (parts.size > 2) return null
    val integerPart = parts[0]
    val fractionPart = parts.getOrNull(1) ?: ""
    if (integerPart.isEmpty() && fractionPart.isEmpty()) return null
    if (!integerPart.all { it.isDigit() } || !fractionPart.all { it.isDigit() }) return null

    val yuan = if (integerPart.isEmpty()) 0L else integerPart.toLongOrNull() ?: return null
    val cents = fractionPart.padEnd(2, '0').take(2).ifEmpty { "0" }.toLongOrNull() ?: return null
    val minor = yuan * 100 + cents
    return if (negative) -minor else minor
}

fun minorToPlainText(minor: Long): String {
    val abs = kotlin.math.abs(minor)
    return "${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
}
