package app.fen.autobook.trigger

data class PaymentTriggerDecision(
    val ruleId: String,
    val sourceLabel: String,
    val pageKey: String,
)

/**
 * 页面命中后的去重。iCost 只防 2 秒内的同事件/同页面重复，不做分钟级冷却；
 * 这样重新打开同一张账单仍然会再次弹。
 */
class PaymentTriggerDetector(
    private val eventCooldownMs: Long = 2_000L,
    private val pageCooldownMs: Long = 2_000L,
) {

    private var lastEventKey: String? = null
    private var lastEventAt = 0L
    private var lastPageKey: String? = null
    private var lastPageAt = 0L

    fun evaluate(
        page: PageContext,
        eventType: Int,
        now: Long,
    ): PaymentTriggerDecision? {
        val rule = PaymentPageRules.match(page) ?: return null
        val pageKey = pageKey(page)
        val eventKey = "$eventType|$pageKey"

        if (eventKey == lastEventKey && now - lastEventAt < eventCooldownMs) return null
        if (pageKey == lastPageKey && now - lastPageAt < pageCooldownMs) return null

        lastEventKey = eventKey
        lastEventAt = now
        lastPageKey = pageKey
        lastPageAt = now
        return PaymentTriggerDecision(ruleId = rule.id, sourceLabel = rule.label, pageKey = pageKey)
    }

    companion object {
        fun pageKey(page: PageContext): String {
            val fingerprint = page.lines.joinToString("\u0001").hashCode()
            return "${page.packageName}|${page.windowClass.orEmpty()}|$fingerprint"
        }
    }
}
