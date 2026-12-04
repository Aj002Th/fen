package app.fen.autobook.trigger

/**
 * 浮层保存/关闭后的页面抑制。
 *
 * 微信账单页在浮层关闭后会继续发 window 事件；只靠 2 秒去重会在 3~4 秒后
 * 再次触发，形成“保存完又弹”的死循环。这里记录刚处理过的页面：
 * - 同一页面 2 分钟内不再弹（重新打开同一账单也不会重复打扰）
 * - 同一窗口 10 秒内不再弹（防止页面文字轻微变化绕过页面 key）
 * - 用户手动关闭做 5 秒短抑制，允许稍后重试
 */
object AutoPopupState {

    private const val SAME_PAGE_MS = 2 * 60_000L
    private const val SAME_WINDOW_MS = 10_000L
    private const val DISMISS_GRACE_MS = 5_000L

    @Volatile
    private var recordedPackage: String? = null

    @Volatile
    private var recordedWindowId: Int = -1

    @Volatile
    private var recordedPageKey: String? = null

    @Volatile
    private var recordedAt: Long = 0L

    @Volatile
    private var dismissedPageKey: String? = null

    @Volatile
    private var dismissedAt: Long = 0L

    fun markRecorded(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ) {
        if (pageKey.isBlank()) return
        recordedPackage = packageName
        recordedWindowId = windowId
        recordedPageKey = pageKey
        recordedAt = now
        dismissedPageKey = null
    }

    fun markDismissed(pageKey: String, now: Long = System.currentTimeMillis()) {
        if (pageKey.isBlank()) return
        dismissedPageKey = pageKey
        dismissedAt = now
    }

    fun isSuppressed(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (pageKey.isBlank()) return false
        if (pageKey == recordedPageKey && now - recordedAt < SAME_PAGE_MS) return true
        if (packageName == recordedPackage &&
            windowId == recordedWindowId &&
            now - recordedAt < SAME_WINDOW_MS
        ) {
            return true
        }
        if (pageKey == dismissedPageKey && now - dismissedAt < DISMISS_GRACE_MS) return true
        return false
    }

    fun suppressionReason(
        packageName: String,
        windowId: Int,
        pageKey: String,
        now: Long = System.currentTimeMillis(),
    ): String? = when {
        pageKey == recordedPageKey && now - recordedAt < SAME_PAGE_MS -> "same-page"
        packageName == recordedPackage && windowId == recordedWindowId &&
            now - recordedAt < SAME_WINDOW_MS -> "same-window"
        pageKey == dismissedPageKey && now - dismissedAt < DISMISS_GRACE_MS -> "just-dismissed"
        else -> null
    }

    /** 测试和调试用。 */
    fun reset() {
        recordedPackage = null
        recordedWindowId = -1
        recordedPageKey = null
        recordedAt = 0L
        dismissedPageKey = null
        dismissedAt = 0L
    }
}
