package app.fen.autobook.trigger

/**
 * 对齐 iCost 的页面状态抑制（f10715n1 + g4/u3）：
 *
 * 浮层出现时记住当前页面；之后同一页面的事件直接跳过，直到页面真的切换。
 * 不靠短冷却来防“保存后又弹”。同一窗口 10 秒内的兜底只用于页面文字轻微变化，
 * 避免页面 key 抖动导致同一页被当成新页。
 */
object AutoPopupState {

    private const val SAME_WINDOW_GRACE_MS = 10_000L
    private const val MAX_AGE_MS = 10 * 60_000L

    @Volatile
    private var shownPackage: String? = null

    @Volatile
    private var shownWindowId: Int = -1

    @Volatile
    private var shownPageKey: String? = null

    @Volatile
    private var shownAt: Long = 0L

    fun markShown(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ) {
        if (pageKey.isBlank()) return
        shownPackage = packageName
        shownWindowId = windowId
        shownPageKey = pageKey
        shownAt = now
    }

    fun isSuppressed(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (pageKey.isBlank()) return false
        if (packageName != shownPackage) return false
        val age = now - shownAt
        if (age > MAX_AGE_MS) return false
        if (windowId >= 0 && windowId == shownWindowId && age < SAME_WINDOW_GRACE_MS) {
            return true
        }
        return pageKey == shownPageKey
    }

    fun suppressionReason(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ): String? {
        if (!isSuppressed(packageName, windowId, pageKey, now)) return null
        val age = now - shownAt
        return if (windowId >= 0 && windowId == shownWindowId && age < SAME_WINDOW_GRACE_MS) {
            "same-window"
        } else {
            "same-page"
        }
    }

    /** 测试和调试用。 */
    fun reset() {
        shownPackage = null
        shownWindowId = -1
        shownPageKey = null
        shownAt = 0L
    }
}
