package app.fen.autobook.trigger

data class PaymentTriggerDecision(
    val sourceId: String,
    val sourceLabel: String,
    val signature: String,
)

/**
 * 纯逻辑：根据前台包名、Activity、页面文本决定是否触发一次记账浮层。
 *
 * 去抖和「同一页只触发一次」放在这里，方便单测；无障碍服务只负责收集事件。
 */
class PaymentTriggerDetector(
    private val packageCooldownMs: Long = 12_000L,
    private val signatureCooldownMs: Long = 180_000L,
) {

    private val lastByPackage = HashMap<String, Long>()
    private val lastBySignature = HashMap<String, Long>()

    fun evaluate(
        packageName: String?,
        windowClass: String?,
        texts: List<String>,
        now: Long,
    ): PaymentTriggerDecision? {
        if (packageName.isNullOrBlank()) return null
        val joined = texts
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(400)
            .joinToString("\n")
        if (joined.isEmpty()) return null

        val source = PaymentSources.forPackage(packageName)
        if (source != null && windowClass != null && source.blockedWindowClasses.any {
                windowClass.endsWith(it) || windowClass.contains(it)
            }
        ) {
            return null
        }

        val signal = if (source != null) {
            source.signals.firstOrNull { joined.contains(it) } ?: return null
        } else {
            val generic = PaymentSources.successSignals.firstOrNull { joined.contains(it) }
                ?: return null
            if (!PaymentSources.hasAmount(joined)) return null
            if (PaymentSources.genericContext.none { joined.contains(it) }) return null
            generic
        }

        val signature = PaymentSources.signature(packageName, signal, joined)
        val lastSignature = lastBySignature[signature]
        if (lastSignature != null && now - lastSignature < signatureCooldownMs) return null
        val lastPackage = lastByPackage[packageName]
        if (lastPackage != null && now - lastPackage < packageCooldownMs) return null

        lastBySignature[signature] = now
        lastByPackage[packageName] = now
        return PaymentTriggerDecision(
            sourceId = source?.id ?: PaymentSources.GENERIC_ID,
            sourceLabel = source?.label ?: PaymentSources.GENERIC_LABEL,
            signature = signature,
        )
    }
}
