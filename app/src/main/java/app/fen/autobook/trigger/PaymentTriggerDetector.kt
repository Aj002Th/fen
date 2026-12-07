package app.fen.autobook.trigger

data class PaymentTriggerDecision(
    val ruleId: String,
    val sourceLabel: String,
    val pageKey: String,
)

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
