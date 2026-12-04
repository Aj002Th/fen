package app.fen.autobook.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentTriggerDetectorTest {

    private fun page(
        packageName: String,
        windowClass: String? = null,
        vararg lines: String,
    ) = PageContext(packageName, windowClass, lines.toList())

    private fun rule(page: PageContext): PageRule? = PaymentPageRules.match(page)

    @Test
    fun `wechat payment result matches`() {
        val page = page(
            PaymentPageRules.WECHAT,
            "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            "支付成功", "¥ 28.50", "完成",
        )
        assertEquals("wechat_payment", rule(page)?.id)
    }

    @Test
    fun `wechat new bill detail matches`() {
        val page = page(
            PaymentPageRules.WECHAT,
            "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            "账单详情", "商户单号 123456", "交易单号 789012", "当前状态", "已收钱", "¥ 28.50",
        )
        assertEquals("wechat_bill_new", rule(page)?.id)
    }

    @Test
    fun `wechat bill without danhao does not match`() {
        val page = page(
            PaymentPageRules.WECHAT,
            "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            "账单详情", "当前状态", "已收钱", "¥ 28.50",
        )
        assertNull(rule(page))
    }

    @Test
    fun `wechat chat text does not match`() {
        val page = page(
            PaymentPageRules.WECHAT,
            "com.tencent.mm.ui.chatting.ChattingUI",
            "支付成功", "¥ 28.50",
        )
        assertNull(rule(page))
    }

    @Test
    fun `wechat list page is excluded`() {
        val page = page(
            PaymentPageRules.WECHAT,
            "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
            "全部明细", "零钱通明细", "单号", "状态", "¥ 28.50",
        )
        assertNull(rule(page))
    }

    @Test
    fun `alipay payment and bill match`() {
        assertEquals(
            "alipay_payment",
            rule(page(PaymentPageRules.ALIPAY, null, "支付成功", "交易方式", "完成"))?.id,
        )
        assertEquals(
            "alipay_bill",
            rule(page(PaymentPageRules.ALIPAY, null, "账单详情", "流水号 123"))?.id,
        )
    }

    @Test
    fun `unionpay payment and bill match`() {
        assertEquals(
            "unionpay_payment",
            rule(page(PaymentPageRules.UNIONPAY, null, "支付成功", "付款方式"))?.id,
        )
        assertEquals(
            "unionpay_bill",
            rule(
                page(
                    PaymentPageRules.UNIONPAY,
                    null,
                    "订单详情", "当前状态", "金额", "时间",
                )
            )?.id,
        )
    }

    @Test
    fun `jd payment and bill match`() {
        assertEquals(
            "jd_payment",
            rule(
                page(
                    PaymentPageRules.JD,
                    "com.jd.lib.cashier.complete.view.CashierCompleteActivity",
                    "查看订单", "支付成功", "¥ 28.50",
                )
            )?.id,
        )
        assertEquals(
            "jd_bill",
            rule(page(PaymentPageRules.JD, null, "账单详情"))?.id,
        )
    }

    @Test
    fun `meituan bill matches`() {
        assertEquals(
            "meituan_bill",
            rule(
                page(
                    PaymentPageRules.MEITUAN,
                    null,
                    "交易类型", "单号", "时间", "交易成功",
                )
            )?.id,
        )
    }

    @Test
    fun `pdd bill matches`() {
        assertEquals(
            "pdd_bill",
            rule(page(PaymentPageRules.PDD, null, "账单详情"))?.id,
        )
    }

    @Test
    fun `taobao payment start and end match`() {
        assertEquals(
            "taobao_payment_start",
            rule(
                page(
                    PaymentPageRules.TAOBAO,
                    null,
                    "账号", "付款方式", "确认付款",
                )
            )?.id,
        )
        assertEquals(
            "taobao_payment_end",
            rule(page(PaymentPageRules.TAOBAO, null, "支付成功", "查看订单"))?.id,
        )
    }

    @Test
    fun `douyin payment and bill match`() {
        assertEquals(
            "douyin_payment",
            rule(
                page(
                    "com.ss.android.ugc.aweme",
                    null,
                    "支付成功", "¥ 28.50", "完成",
                )
            )?.id,
        )
        assertEquals(
            "douyin_bill",
            rule(
                page(
                    "com.ss.android.ugc.aweme",
                    null,
                    "账单详情",
                )
            )?.id,
        )
    }

    @Test
    fun `dcep payment and bill match`() {
        assertEquals(
            "dcep_payment",
            rule(
                page(
                    PaymentPageRules.DCEP,
                    null,
                    "转钱成功", "¥ 28.50", "完成",
                )
            )?.id,
        )
        assertEquals(
            "dcep_bill",
            rule(page(PaymentPageRules.DCEP, null, "交易详情"))?.id,
        )
    }

    @Test
    fun `delay follows icost source groups`() {
        assertEquals(300L, PaymentPageRules.delayFor(PaymentPageRules.ALIPAY))
        assertEquals(300L, PaymentPageRules.delayFor(PaymentPageRules.MEITUAN))
        assertEquals(300L, PaymentPageRules.delayFor("com.ss.android.ugc.aweme"))
        assertEquals(120L, PaymentPageRules.delayFor(PaymentPageRules.WECHAT))
        assertEquals(120L, PaymentPageRules.delayFor(PaymentPageRules.UNIONPAY))
        assertEquals(120L, PaymentPageRules.delayFor(PaymentPageRules.JD))
    }

    @Test
    fun `same page within two seconds is deduped`() {
        val detector = PaymentTriggerDetector()
        val page = page(PaymentPageRules.WECHAT, null, "支付成功", "完成")
        assertNotNull(detector.evaluate(page, 32, now = 1_000L))
        assertNull(detector.evaluate(page, 32, now = 2_500L))
    }

    @Test
    fun `same page after two seconds fires again`() {
        val detector = PaymentTriggerDetector()
        val page = page(PaymentPageRules.WECHAT, null, "支付成功", "完成")
        assertNotNull(detector.evaluate(page, 32, now = 1_000L))
        assertNotNull(detector.evaluate(page, 32, now = 3_100L))
    }

    @Test
    fun `different page within two seconds still fires`() {
        val detector = PaymentTriggerDetector()
        val first = page(PaymentPageRules.WECHAT, null, "支付成功", "完成", "¥ 1.00")
        val second = page(PaymentPageRules.WECHAT, null, "支付成功", "完成", "¥ 2.00")
        assertNotNull(detector.evaluate(first, 32, now = 1_000L))
        assertNotNull(detector.evaluate(second, 32, now = 1_500L))
    }

    @Test
    fun `meituan and pdd list pages are excluded`() {
        val meituan = page(
            PaymentPageRules.MEITUAN,
            null,
            "交易记录", "筛选", "选择月份", "账单详情",
        )
        assertNull(rule(meituan))

        val pdd = page(
            PaymentPageRules.PDD,
            null,
            "交易记录", "筛选", "支出¥ 10.00", "收入¥ 0.00", "交易金额",
            "2026年12月", "全部", "账单详情",
        )
        assertNull(rule(pdd))
    }
}
