package app.fen.autobook.trigger

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.fen.autobook.overlay.BookkeepingOverlayService

/**
 * 只做一件事：监听前台支付结果页，延迟 450ms 确认后拉起记账浮层。
 *
 * 不解析金额/商户，不写库；浮层里的内容全部由用户手填。
 */
class PaymentAccessibilityService : AccessibilityService() {

    private companion object {
        const val TAG = "FenAutoPopup"
        const val CONFIRM_DELAY_MS = 450L
        const val MAX_NODES = 1_500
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
        if (BookkeepingOverlayService.isVisible) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                activePackage = packageName
                pendingTexts.clear()
                if (PaymentSources.forPackage(packageName) != null) {
                    event.className?.toString()?.let { windowClassByPackage[packageName] = it }
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> Unit
            else -> return
        }

        if (!AutoPopupSettings.isEnabled(this)) return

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

        val source = PaymentSources.forPackage(packageName)
        if (source == null) {
            // 非白名单 App 只在事件本身已经带着成功字样时才延迟确认，避免每个页面都扫节点。
            val quickText = buildString {
                event.text.forEach { append(it).append('\n') }
                event.contentDescription?.let { append(it) }
            }
            if (PaymentSources.successSignals.none { quickText.contains(it) }) return
        }

        scheduleConfirm(packageName)
    }

    private fun scheduleConfirm(packageName: String) {
        pendingConfirm?.let { handler.removeCallbacks(it) }
        val task = Runnable {
            pendingConfirm = null
            confirm(packageName)
        }
        pendingConfirm = task
        handler.postDelayed(task, CONFIRM_DELAY_MS)
    }

    private fun confirm(packageName: String) {
        if (!AutoPopupSettings.isEnabled(this)) return
        if (BookkeepingOverlayService.isVisible) return
        val rootTexts = collectTexts(packageName)
        val fallbackTexts = if (rootTexts.isEmpty() && activePackage == packageName) {
            pendingTexts.toList()
        } else {
            emptyList()
        }
        val texts = (rootTexts + fallbackTexts).distinct()
        pendingTexts.clear()
        if (texts.isEmpty()) {
            Log.d(TAG, "$packageName: no text nodes")
            return
        }
        val decision = detector.evaluate(
            packageName = packageName,
            windowClass = windowClassByPackage[packageName],
            texts = texts,
            now = System.currentTimeMillis(),
        ) ?: return

        val started = AutoPopupSettings.startOverlay(this, decision.sourceLabel)
        Log.i(
            TAG,
            "trigger ${decision.sourceLabel} from $packageName, overlay started=$started",
        )
    }

    private fun collectTexts(packageName: String): List<String> {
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

        val texts = LinkedHashSet<String>()
        roots.forEach { root ->
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val node = queue.removeFirst()
                visited++
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts += it }
                node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    texts += it
                }
                for (index in 0 until node.childCount) {
                    node.getChild(index)?.let { queue.add(it) }
                }
            }
        }
        return texts.toList()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        pendingConfirm?.let { handler.removeCallbacks(it) }
        pendingConfirm = null
        pendingTexts.clear()
        super.onDestroy()
    }
}
