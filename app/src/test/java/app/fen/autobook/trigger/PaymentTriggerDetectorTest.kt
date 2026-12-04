package app.fen.autobook.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentTriggerDetectorTest {

    @Test
    fun `detects wechat payment result`() {
        val detector = PaymentTriggerDetector()
        val decision = detector.evaluate(
            packageName = "com.tencent.mm",
            windowClass = "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            windowId = 11,
            texts = listOf("支付成功", "¥ 28.50", "返回商家"),
            now = 1_000L,
        )
        assertEquals("微信支付", decision?.sourceLabel)
    }

    @Test
    fun `detects wechat bill status`() {
        val detector = PaymentTriggerDetector()
        val decision = detector.evaluate(
            packageName = "com.tencent.mm",
            windowClass = "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            windowId = 12,
            texts = listOf("已支付", "¥ 12.00"),
            now = 1_000L,
        )
        assertEquals("微信支付", decision?.sourceLabel)
    }

    @Test
    fun `detects wechat transfer`() {
        val detector = PaymentTriggerDetector()
        val decision = detector.evaluate(
            packageName = "com.tencent.mm",
            windowClass = "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            windowId = 13,
            texts = listOf("转账成功", "¥ 100.00"),
            now = 1_000L,
        )
        assertEquals("微信支付", decision?.sourceLabel)
    }

    @Test
    fun `ignores wechat chat page even with success words`() {
        val detector = PaymentTriggerDetector()
        val decision = detector.evaluate(
            packageName = "com.tencent.mm",
            windowClass = "com.tencent.mm.ui.chatting.ChattingUI",
            windowId = 14,
            texts = listOf("支付成功", "¥ 28.50"),
            now = 1_000L,
        )
        assertNull(decision)
    }

    @Test
    fun `detects whitelisted package without amount`() {
        val detector = PaymentTriggerDetector()
        val decision = detector.evaluate(
            packageName = "com.eg.android.AlipayGphone",
            windowClass = "com.alipay.android.msp.ui.views.MspContainerActivity",
            windowId = 15,
            texts = listOf("支付成功"),
            now = 1_000L,
        )
        assertEquals("支付宝", decision?.sourceLabel)
    }

    @Test
    fun `generic app needs amount and result context`() {
        val detector = PaymentTriggerDetector()
        assertNull(
            detector.evaluate(
                packageName = "com.example.shop",
                windowClass = null,
                windowId = 21,
                texts = listOf("支付成功"),
                now = 1_000L,
            )
        )
        assertNull(
            detector.evaluate(
                packageName = "com.example.shop",
                windowClass = null,
                windowId = 22,
                texts = listOf("支付成功", "¥ 12.00"),
                now = 2_000L,
            )
        )
        assertEquals(
            "支付完成",
            detector.evaluate(
                packageName = "com.example.shop",
                windowClass = null,
                windowId = 23,
                texts = listOf("支付成功", "¥ 12.00", "查看订单"),
                now = 3_000L,
            )?.sourceLabel,
        )
    }

    @Test
    fun `same page does not fire twice`() {
        val detector = PaymentTriggerDetector()
        val texts = listOf("支付成功", "¥ 28.50", "返回商家")
        val first = detector.evaluate("com.tencent.mm", null, 31, texts, now = 1_000L)
        val second = detector.evaluate("com.tencent.mm", null, 31, texts, now = 30_000L)
        assertEquals("微信支付", first?.sourceLabel)
        assertNull(second)
    }

    @Test
    fun `different bill window with same text can fire`() {
        val detector = PaymentTriggerDetector()
        val texts = listOf("支付成功", "¥ 28.50")
        val first = detector.evaluate("com.tencent.mm", null, 41, texts, now = 1_000L)
        val second = detector.evaluate("com.tencent.mm", null, 42, texts, now = 3_000L)
        assertEquals("微信支付", first?.sourceLabel)
        assertEquals("微信支付", second?.sourceLabel)
    }

    @Test
    fun `same window with a different bill can fire`() {
        val detector = PaymentTriggerDetector()
        val first = detector.evaluate(
            "com.tencent.mm", null, 51,
            listOf("支付成功", "¥ 28.50"), now = 1_000L,
        )
        val second = detector.evaluate(
            "com.tencent.mm", null, 51,
            listOf("支付成功", "¥ 6.00"), now = 20_000L,
        )
        assertEquals("微信支付", first?.sourceLabel)
        assertEquals("微信支付", second?.sourceLabel)
    }

    @Test
    fun `other packages are handled independently`() {
        val detector = PaymentTriggerDetector()
        assertEquals(
            "微信支付",
            detector.evaluate(
                "com.tencent.mm", null, 61,
                listOf("支付成功", "¥ 1.00"), now = 1_000L,
            )?.sourceLabel,
        )
        assertEquals(
            "美团",
            detector.evaluate(
                "com.sankuai.meituan", null, 62,
                listOf("支付成功", "¥ 2.00"), now = 2_000L,
            )?.sourceLabel,
        )
    }
}
