package app.fen.autobook.trigger

/**
 * 对齐 iCost 的页面状态抑制（f10715n1 + g4/u3），并补上 Fen 没有字段解析带来的一个差异：
 *
 * iCost 在真实支付后会把后续账单页识别成同一笔/重复账单，不再弹。Fen 不解析金额和商户，
 * 所以保存后额外用“同一来源 + 同一金额”抑制一小段时间，覆盖“支付成功页 → 账单详情页”
 * 这种页面切换；历史账单页本身仍靠页面指纹抑制。
 */
object AutoPopupState {

    private const val SAME_WINDOW_GRACE_MS = 10_000L
    private const val MAX_AGE_MS = 10 * 60_000L
    private const val SAVED_FLOW_MS = 60_000L
    private const val SAVED_FLOW_FALLBACK_MS = 5_000L

    @Volatile
    private var shownPackage: String? = null

    @Volatile
    private var shownWindowId: Int = -1

    @Volatile
    private var shownPageKey: String? = null

    @Volatile
    private var shownAt: Long = 0L

    @Volatile
    private var shownAmounts: Set<String> = emptySet()

    @Volatile
    private var savedPackage: String? = null

    @Volatile
    private var savedAt: Long = 0L

    @Volatile
    private var savedAmounts: Set<String> = emptySet()

    fun markShown(
        packageName: String,
        windowId: Int,
        pageKey: String,
        amountTokens: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ) {
        if (pageKey.isBlank()) return
        shownPackage = packageName
        shownWindowId = windowId
        shownPageKey = pageKey
        shownAt = now
        shownAmounts = amountTokens
    }

    fun markSaved(
        packageName: String,
        windowId: Int,
        pageKey: String,
        amountTokens: Set<String>,
        now: Long = System.currentTimeMillis(),
    ) {
        if (pageKey.isBlank()) return
        savedPackage = packageName
        savedAt = now
        savedAmounts = amountTokens.ifEmpty { shownAmounts }
    }

    fun isSuppressed(
        packageName: String,
        windowId: Int,
        pageKey: String,
        amountTokens: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): Boolean = suppressionReason(packageName, windowId, pageKey, amountTokens, now) != null

    fun suppressionReason(
        packageName: String,
        windowId: Int,
        pageKey: String,
        amountTokens: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): String? {
        if (pageKey.isNotBlank() && packageName == shownPackage) {
            val age = now - shownAt
            if (age <= MAX_AGE_MS) {
                if (windowId >= 0 && windowId == shownWindowId && age < SAME_WINDOW_GRACE_MS) {
                    return "same-window"
                }
                if (pageKey == shownPageKey) return "same-page"
            }
        }
        if (packageName == savedPackage) {
            val savedAge = now - savedAt
            if (savedAge in 0 until SAVED_FLOW_MS) {
                val saved = savedAmounts
                if (saved.isNotEmpty()) {
                    if (amountTokens.any { it in saved }) return "saved-transaction"
                } else if (savedAge < SAVED_FLOW_FALLBACK_MS) {
                    return "saved-flow"
                }
            }
        }
        return null
    }

    /** 测试和调试用。 */
    fun reset() {
        shownPackage = null
        shownWindowId = -1
        shownPageKey = null
        shownAt = 0L
        shownAmounts = emptySet()
        savedPackage = null
        savedAt = 0L
        savedAmounts = emptySet()
    }
}
