package app.fen.autobook.trigger

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.fen.BuildConfig
import app.fen.autobook.overlay.BookkeepingOverlayService

/**
 * iCost 风格的触发层：
 * - 只处理支持的包和支付结果/账单详情页模板
 * - 分来源 120ms / 300ms 延迟
 * - 2 秒同事件/同页面去重
 * - 列表页/入口页直接跳过
 *
 * 不解析金额/商户，也不自动写库；模板命中后只负责拉起 Fen 的手动记账浮层。
 */
class PaymentAccessibilityService : AccessibilityService() {

    private companion object {
        const val TAG = "FenAutoPopup"
        const val MAX_NODES = 2_000
        const val WECHAT_CONTENT_DELAY_MS = 100L

        val SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "miui.systemui.plugin",
            "com.miui.home",
            "com.android.launcher",
            "com.android.launcher2",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
            "com.huawei.android.launcher",
            "com.oppo.launcher",
            "com.vivo.launcher",
            "com.sec.android.app.launcher",
        )

        val PAGE_KEYWORDS = Regex(
            "支付|付款|交易|账单|详情|金额|成功|完成|已付|退款|转账|收款|红包|零钱|商户|订单|单号|余额|时间|状态|¥|￥|元",
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private val detector = PaymentTriggerDetector()
    private val windowClassByPackage = HashMap<String, String>()
    private val pendingTexts = LinkedHashSet<String>()

    private var activePackage: String? = null
    private var lastTextPackage: String? = null
    private var pendingConfirm: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "accessibility connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return
        if (packageName in SYSTEM_PACKAGES) return
        if (BookkeepingOverlayService.isVisible) return
        if (!PaymentPageRules.isSupported(packageName)) return
        if (!AutoPopupSettings.isEnabled(this)) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                activePackage = packageName
                pendingTexts.clear()
                event.className?.toString()?.let { windowClassByPackage[packageName] = it }
                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "window $packageName class=${event.className} id=${event.windowId}",
                    )
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> Unit
            else -> return
        }

        if (lastTextPackage != packageName) {
            pendingTexts.clear()
            lastTextPackage = packageName
        }
        event.text.forEach { text ->
            text.toString().trim().takeIf { it.isNotEmpty() }?.let { pendingTexts += it }
        }
        event.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
            pendingTexts += it
        }
        if (pendingTexts.size > 120) {
            val keep = pendingTexts.toList().takeLast(120)
            pendingTexts.clear()
            pendingTexts.addAll(keep)
        }

        scheduleConfirm(packageName, event.windowId, event.eventType)
    }

    private fun scheduleConfirm(packageName: String, windowId: Int, eventType: Int) {
        pendingConfirm?.let { handler.removeCallbacks(it) }
        val delay = if (
            packageName == PaymentPageRules.WECHAT &&
            eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            WECHAT_CONTENT_DELAY_MS
        } else {
            PaymentPageRules.delayFor(packageName)
        }
        val task = Runnable {
            pendingConfirm = null
            confirm(packageName, windowId, eventType)
        }
        pendingConfirm = task
        handler.postDelayed(task, delay)
    }

    private fun confirm(packageName: String, windowId: Int, eventType: Int) {
        if (!AutoPopupSettings.isEnabled(this)) return
        if (BookkeepingOverlayService.isVisible) return

        val rootLines = collectLines(packageName)
        val fallbackLines = if (rootLines.isEmpty() && activePackage == packageName) {
            pendingTexts.map { PageLine(it) }
        } else {
            emptyList()
        }
        val lines = PageText.fromLines(rootLines + fallbackLines)
        pendingTexts.clear()
        val page = PageContext(
            packageName = packageName,
            windowClass = windowClassByPackage[packageName],
            lines = lines,
        )

        if (page.lines.isEmpty()) {
            Log.d(TAG, "$packageName win=$windowId: no page text")
            return
        }

        val excluded = PaymentPageRules.isListOrEntryPage(page)
        val matchedRule = PaymentPageRules.match(page)
        val pageKey = PaymentTriggerDetector.pageKey(page)
        val amountTokens = page.amountTokens()
        val now = System.currentTimeMillis()
        val suppression = AutoPopupState.suppressionReason(
            packageName = packageName,
            windowId = windowId,
            pageKey = pageKey,
            amountTokens = amountTokens,
            now = now,
        )

        if (BuildConfig.DEBUG) {
            logPage(page, windowId, eventType, excluded, matchedRule, suppression)
        }
        if (suppression != null) {
            if (BuildConfig.DEBUG) {
                Log.i(
                    TAG,
                    "suppressed pkg=$packageName win=$windowId reason=$suppression " +
                        "amounts=$amountTokens",
                )
            }
            return
        }

        val decision = detector.evaluate(page, eventType, now)
        if (decision == null) return

        val started = AutoPopupSettings.startOverlay(
            context = this,
            sourceLabel = decision.sourceLabel,
            pagePackage = packageName,
            pageKey = pageKey,
            windowId = windowId,
            amountTokens = amountTokens.toList(),
        )
        Log.i(
            TAG,
            "trigger ${decision.sourceLabel} rule=${decision.ruleId} " +
                "pkg=$packageName win=$windowId, overlay started=$started",
        )
    }

    private fun logPage(
        page: PageContext,
        windowId: Int,
        eventType: Int,
        excluded: Boolean,
        matchedRule: PageRule?,
        suppression: String?,
    ) {
        val interesting = page.lines.asSequence()
            .map { it.replace('\n', ' ').trim() }
            .filter { it.isNotEmpty() && it.length <= 120 && PAGE_KEYWORDS.containsMatchIn(it) }
            .distinct()
            .take(28)
            .toList()
        if (matchedRule == null && interesting.isEmpty()) {
            Log.d(
                TAG,
                "no-template pkg=${page.packageName} win=$windowId " +
                    "class=${page.windowClass} type=$eventType excluded=$excluded",
            )
            return
        }
        Log.i(
            TAG,
            "page pkg=${page.packageName} win=$windowId type=$eventType " +
                "class=${page.windowClass} excluded=$excluded " +
                "rule=${matchedRule?.id ?: "-"} suppression=${suppression ?: "-"} " +
                "texts=$interesting",
        )
    }

    private fun collectLines(packageName: String): List<PageLine> {
        val roots = LinkedHashSet<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { root ->
            if (root.packageName?.toString() == packageName) roots += root
        }
        runCatching {
            windows.forEach { window ->
                val root = window.root ?: return@forEach
                if (root.packageName?.toString() == packageName) roots += root
            }
        }

        val lines = ArrayList<PageLine>()
        val seen = HashSet<String>()
        val rect = Rect()
        roots.forEach { root ->
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val node = queue.removeFirst()
                visited++
                addLine(node.text, node, rect, lines, seen)
                addLine(node.contentDescription, node, rect, lines, seen)
                for (index in 0 until node.childCount) {
                    node.getChild(index)?.let { queue.add(it) }
                }
            }
        }
        return lines
    }

    private fun addLine(
        value: CharSequence?,
        node: AccessibilityNodeInfo,
        rect: Rect,
        lines: MutableList<PageLine>,
        seen: MutableSet<String>,
    ) {
        val text = value?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val key = "$text|${node.hashCode()}"
        if (!seen.add(key)) return
        node.getBoundsInScreen(rect)
        lines += PageLine(text = text, top = rect.top, left = rect.left)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        pendingConfirm?.let { handler.removeCallbacks(it) }
        pendingConfirm = null
        pendingTexts.clear()
        super.onDestroy()
    }
}
