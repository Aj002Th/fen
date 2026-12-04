package app.fen.autobook.trigger

data class PaymentTriggerDecision(
    val sourceId: String,
    val sourceLabel: String,
    val pageKey: String,
)

/**
 * 纯逻辑：根据前台包名、窗口、页面文本决定是否触发一次记账浮层。
 *
 * 去重以「页面」为单位：同一个窗口的同一个页面只弹一次；换一笔账单/换一个窗口
 * 仍然可以弹。这样既不会对同一页的事件风暴重复弹窗，也不会因为金额相同而吞掉
 * 下一笔。
 */
class PaymentTriggerDetector(
    private val packageCooldownMs: Long = 1_500L,
    private val pageCooldownMs: Long = 10 * 60_000L,
) {

    private data class PageHit(val signature: String, val at: Long)

    private val pages = HashMap<String, PageHit>()
    private val lastByPackage = HashMap<String, Long>()
    private val lastBySignature = HashMap<String, Long>()

    fun evaluate(
        packageName: String?,
        windowClass: String?,
        windowId: Int,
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
        // WeChat 等 App 每次打开账单都是新的 WebView 窗口；同一个窗口里换了内容也算新页面。
        val pageKey = if (windowId > 0) "$packageName:$windowId" else signature
        val previous = pages[pageKey]
        if (previous != null && previous.signature == signature &&
            now - previous.at < pageCooldownMs
        ) {
            return null
        }
        if (windowId <= 0) {
            val lastSignature = lastBySignature[signature]
            if (lastSignature != null && now - lastSignature < pageCooldownMs) return null
        }
        val lastPackage = lastByPackage[packageName]
        if (lastPackage != null && now - lastPackage < packageCooldownMs) return null

        pages[pageKey] = PageHit(signature, now)
        lastBySignature[signature] = now
        lastByPackage[packageName] = now
        prune(now)
        return PaymentTriggerDecision(
            sourceId = source?.id ?: PaymentSources.GENERIC_ID,
            sourceLabel = source?.label ?: PaymentSources.GENERIC_LABEL,
            pageKey = pageKey,
        )
    }

    private fun prune(now: Long) {
        if (pages.size <= 64) return
        val iterator = pages.entries.iterator()
        while (iterator.hasNext()) {
            val hit = iterator.next().value
            if (now - hit.at > 30 * 60_000L) iterator.remove()
        }
    }
}
