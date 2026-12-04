package app.fen.autobook.trigger

/**
 * 一个支付来源：包名 + 结果页信号。
 *
 * 这里不做金额、商户、分类识别，只判断「当前页面像不像刚支付完成」。
 * 识别只用于决定要不要弹记账浮层，弹层里的内容始终由用户手动填写。
 */
data class PaymentSource(
    val id: String,
    val label: String,
    val packages: Set<String>,
    val signals: Set<String> = PaymentSources.successSignals,
    /** 这些 Activity 里出现信号不触发，用来避开聊天页、列表页之类的误判。 */
    val blockedWindowClasses: Set<String> = emptySet(),
)

object PaymentSources {

    const val GENERIC_ID = "generic"
    const val GENERIC_LABEL = "支付完成"

    val successSignals: Set<String> = setOf(
        "支付成功",
        "付款成功",
        "交易成功",
        "支付完成",
        "付款完成",
        // 缴费、充值、扣款、消费同样是一次支付，只是不同 App 的文案不同。
        "缴费成功",
        "充值成功",
        "扣款成功",
        "消费成功",
        // 账单/订单详情里常见的状态文案。
        "已支付",
        "已付款",
        "交易完成",
    )

    /** 非白名单 App 需要更强的结果页特征，避免普通页面提到「支付成功」就弹。 */
    val genericContext: Set<String> = setOf(
        "返回商家",
        "查看订单",
        "查看账单",
        "支付方式",
        "付款方式",
        "交易单号",
        "订单号",
        "实付",
        "付款金额",
        "交易金额",
        "完成",
    )

    private val wechat = PaymentSource(
        id = "wechat",
        label = "微信支付",
        packages = setOf("com.tencent.mm"),
        signals = successSignals + setOf("转账成功"),
        blockedWindowClasses = setOf(
            "com.tencent.mm.ui.chatting.ChattingUI",
            "com.tencent.mm.ui.LauncherUI",
        ),
    )

    private val alipay = PaymentSource(
        id = "alipay",
        label = "支付宝",
        packages = setOf("com.eg.android.AlipayGphone"),
        signals = successSignals + setOf("支付成功", "交易成功", "转账成功"),
    )

    private val unionpay = PaymentSource(
        id = "unionpay",
        label = "云闪付",
        packages = setOf("com.unionpay"),
    )

    private val jd = PaymentSource(
        id = "jd",
        label = "京东",
        packages = setOf("com.jingdong.app.mall"),
        signals = successSignals + setOf("订单支付成功"),
    )

    private val jdFinance = PaymentSource(
        id = "jd_finance",
        label = "京东金融",
        packages = setOf("com.jd.jrapp"),
        signals = successSignals + setOf("订单支付成功"),
    )

    private val meituan = PaymentSource(
        id = "meituan",
        label = "美团",
        packages = setOf("com.sankuai.meituan"),
        signals = successSignals + setOf("订单支付成功"),
    )

    private val meituanTakeout = PaymentSource(
        id = "meituan_takeout",
        label = "美团外卖",
        packages = setOf("com.sankuai.meituan.takeoutnew"),
        signals = successSignals + setOf("订单支付成功"),
    )

    private val pdd = PaymentSource(
        id = "pdd",
        label = "拼多多",
        packages = setOf("com.xunmeng.pinduoduo"),
        signals = successSignals + setOf("支付成功"),
    )

    private val taobao = PaymentSource(
        id = "taobao",
        label = "淘宝",
        packages = setOf("com.taobao.taobao"),
    )

    private val tmall = PaymentSource(
        id = "tmall",
        label = "天猫",
        packages = setOf("com.tmall.wireless"),
        signals = successSignals + setOf("支付成功"),
    )

    private val douyin = PaymentSource(
        id = "douyin",
        label = "抖音",
        packages = setOf(
            "com.ss.android.ugc.aweme",
            "com.ss.android.ugc.aweme.lite",
        ),
    )

    val all: List<PaymentSource> = listOf(
        wechat,
        alipay,
        unionpay,
        jd,
        jdFinance,
        meituan,
        meituanTakeout,
        pdd,
        taobao,
        tmall,
        douyin,
    )

    private val byPackage: Map<String, PaymentSource> =
        all.flatMap { source -> source.packages.map { it to source } }.toMap()

    fun forPackage(packageName: String?): PaymentSource? =
        packageName?.let { byPackage[it] }

    private val amountRegex = Regex("""(?:[¥￥]\s*\d[\d,]*(?:\.\d{1,2})?)|(?:\d[\d,]*(?:\.\d{1,2})?\s*元)""")

    fun amountToken(text: String): String? =
        amountRegex.find(text)?.value?.replace(" ", "")

    fun hasAmount(text: String): Boolean = amountRegex.containsMatchIn(text)

    /** 同一个页面反复触发时用的指纹：来源 + 信号 + 金额；没有金额就取信号所在行。 */
    fun signature(packageName: String, signal: String, joined: String): String {
        val amount = amountToken(joined)
        if (amount != null) return "$packageName|$signal|$amount"
        val line = joined.lineSequence()
            .firstOrNull { it.contains(signal) }
            ?.trim()
            ?.take(40)
            .orEmpty()
        return "$packageName|$signal|$line"
    }
}
