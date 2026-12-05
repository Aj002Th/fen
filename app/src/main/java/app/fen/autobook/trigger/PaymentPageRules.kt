package app.fen.autobook.trigger

/** iCost 识别页面的核心规则：按来源匹配支付结果页和账单详情页，而不是只找“支付成功”。 */
object PaymentPageRules {

    const val WECHAT = "com.tencent.mm"
    const val ALIPAY = "com.eg.android.AlipayGphone"
    const val CMB = "com.mybank.android.phone"
    const val UNIONPAY = "com.unionpay"
    const val JD = "com.jingdong.app.mall"
    const val JD_FINANCE = "com.jd.jrapp"
    const val JD_WAIMAI = "com.jd.waimai"
    const val MEITUAN = "com.sankuai.meituan"
    const val MEITUAN_TAKEOUT = "com.sankuai.meituan.takeoutnew"
    const val MEITUAN_YOUXUAN = "com.sankuai.youxuan"
    const val DIANPING = "com.dianping.v1"
    const val PDD = "com.xunmeng.pinduoduo"
    const val TAOBAO = "com.taobao.taobao"
    const val TMALL = "com.tmall.wireless"
    const val DCEP = "cn.gov.pbc.dcep"
    const val DOUYIN_PREFIX = "com.ss.android.ugc"

    val supportedPackages: Set<String> = setOf(
        WECHAT,
        ALIPAY,
        CMB,
        UNIONPAY,
        JD,
        JD_FINANCE,
        JD_WAIMAI,
        MEITUAN,
        MEITUAN_TAKEOUT,
        MEITUAN_YOUXUAN,
        DIANPING,
        PDD,
        TAOBAO,
        TMALL,
        DCEP,
    )

    private val meituanPackages = setOf(
        MEITUAN,
        MEITUAN_TAKEOUT,
        MEITUAN_YOUXUAN,
        DIANPING,
    )

    fun isSupported(packageName: String): Boolean =
        packageName in supportedPackages || packageName.startsWith(DOUYIN_PREFIX)

    /** iCost：支付宝/美团系/抖音 300ms，其余支持来源 120ms。 */
    fun delayFor(packageName: String): Long = when {
        packageName == ALIPAY -> 300L
        packageName in meituanPackages -> 300L
        packageName.startsWith(DOUYIN_PREFIX) -> 300L
        else -> 120L
    }

    fun match(page: PageContext): PageRule? {
        if (!isSupported(page.packageName)) return null
        if (isListOrEntryPage(page)) return null
        return all.firstOrNull { it.appliesTo(page.packageName) && it.matches(page) }
    }

    /** 明确排除账单列表、首页、入口页，避免“翻账单”时误弹。 */
    fun isListOrEntryPage(page: PageContext): Boolean {
        val pkg = page.packageName
        return when {
            pkg == WECHAT -> {
                (page.exact("浮窗") && page.exact("搜索")) ||
                    (page.exact("全部明细") && page.exact("零钱通明细")) ||
                    (page.exact("零钱明细") && page.exact("全部明细"))
            }
            pkg == ALIPAY -> {
                (page.exact("扫一扫") && page.exact("收付款")) ||
                    (page.exact("发红包") && page.exact("向TA转账"))
            }
            pkg == JD || pkg == JD_FINANCE || pkg == JD_WAIMAI -> {
                page.exact("开卡礼活动规则") ||
                    (page.exact("交易记录") && page.exact("筛选") && page.exact("还款") &&
                        page.exact("支出") && page.exact("收入") && page.exact("退款") &&
                        page.exact("收支统计") && page.size > 10)
            }
            pkg in meituanPackages -> {
                page.exact("交易记录") && page.exact("筛选") &&
                    (page.exact("选择月份") || page.exact("全部账单") || page.exact("收支统计"))
            }
            pkg == PDD -> {
                page.size >= 8 && page.exact("交易记录") && page.exact("筛选") &&
                    (page.contains("支出¥") || page.contains("收入¥") ||
                        page.contains("交易金额") || page.hasAmountText())
            }
            pkg.startsWith(DOUYIN_PREFIX) -> {
                page.exact("交易记录") && page.exact("筛选") &&
                    (page.exact("选择月份") || page.contains("支出¥") || page.contains("收入¥"))
            }
            pkg == TAOBAO || pkg == TMALL -> {
                page.windowClass?.endsWith("TMMainTabActivity") == true &&
                    page.last() != "购物车"
            }
            else -> false
        }
    }

    private fun rule(
        id: String,
        label: String,
        packages: Set<String>,
        matches: (PageContext) -> Boolean,
    ) = PageRule(id, label, packages, matches)

    private val wechatLqtClasses = setOf(
        "com.tencent.mm.plugin.wallet.balance.ui.lqt.WalletLqtSaveFetchFinishUI",
        "com.tencent.mm.plugin.wallet.balance.ui.lqt.WalletLqtSaveFetchFinishProgressNewUI",
    )

    private val wechatPaymentClasses = setOf(
        "com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",
        "com.tencent.mm.plugin.remittance.ui.RemittanceUI",
        "com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI",
        "com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI",
        "com.tencent.mm.plugin.wallet_index.ui.OrderHandlerUI",
        "com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI",
        "com.tencent.mm.plugin.aa.ui.PaylistAAUI",
        "com.tencent.mm.plugin.wallet.balance.ui.WalletBalanceResultUI",
    )

    private val wechatRedPacketClasses = setOf(
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyReceiveUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyBusiReceiveUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyBusiDetailUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyDetailUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewReceiveUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI",
        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyBeforeDetailUI",
    )

    private val alipayPaymentClasses = setOf(
        "com.alipay.android.msp.ui.views.MspUniRenderActivity",
        "com.alipay.android.phone.discovery.envelope.get.SnsCouponDetailActivity",
        "com.alipay.android.msp.ui.views.MspContainerActivity",
    )

    private val jdCashierClasses = setOf(
        "com.jd.lib.cashier.complete.view.CashierCompleteActivity",
        "com.jingdong.app.mall.bundle.cashierfinish.view.CashierUserContentCompleteActivity",
    )

    private val all: List<PageRule> = listOf(
        // ---------------- 微信 ----------------
        rule("wechat_lqt", "微信支付", setOf(WECHAT)) { page ->
            page.windowClass.orEmpty() in wechatLqtClasses
        },
        rule("wechat_red_packet", "微信支付", setOf(WECHAT)) { page ->
            page.windowClass.orEmpty() in wechatRedPacketClasses ||
                (page.contains("返回") && page.contains("的红包") &&
                    (page.contains("未领取的红包，将于24小时后发起退款") ||
                        page.contains("已存入零钱") ||
                        (page.contains("个红包共") && page.contains("元"))))
        },
        rule("wechat_receipt", "微信支付", setOf(WECHAT)) { page ->
            page.contains("收款详情") && !page.contains("群收款")
        },
        rule("wechat_bill_new", "微信支付", setOf(WECHAT)) { page ->
            if (page.size < 4 ||
                page.containsAny("支付金额", "退款金额") ||
                (page.contains("账单") && page.contains("常见问题")) ||
                page.contains("零钱通明细") ||
                !page.contains("单号")
            ) {
                return@rule false
            }
            (page.containsAny("状态", "本服务由财付通提供") &&
                page.containsAny("本服务由财付通提供", "提现单号", "账单服务", "商户单号")) ||
                (page.contains("交易单号") && page.contains("零钱通余额")) ||
                (page.contains("时间") && page.containsAny("余额", "零钱余额", "退款单号")) ||
                (page.contains("当前状态") && page.containsAny("已收钱", "已存入经营账户")) ||
                (page.contains("还款成功") && (page.contains("还款金额") || page.hasAmountText()))
        },
        rule("wechat_bill_old", "微信支付", setOf(WECHAT)) { page ->
            page.contains("零钱提现") && page.contains("到账成功")
        },
        rule("wechat_payment", "微信支付", setOf(WECHAT)) { page ->
            page.windowClass.orEmpty() in wechatPaymentClasses ||
                (page.containsAny("支付方式", "付款方式", "支付工具", "资金渠道") &&
                    page.containsAny("使用密码", "使用指纹", "更改", "请输入支付密码")) ||
                (page.containsAny("收付款", "付款码") &&
                    page.containsAny("向商家付款", "二维码收款")) ||
                (page.contains("支付成功") &&
                    page.containsAny("完成", "返回商家") &&
                    !page.containsAny("状态", "单号", "浮窗", "查看账单详情", "订单支付成功通知"))
        },

        // ---------------- 支付宝 / 招商银行 ----------------
        rule("alipay_transfer", "支付宝", setOf(ALIPAY)) { page ->
            page.contains("转账成功")
        },
        rule("alipay_bill", "支付宝", setOf(ALIPAY, CMB)) { page ->
            page.containsAny("账单详情", "网商银行·账单详情", "余额明细详情") ||
                (page.contains("转入详情") && page.contains("转入到:余利宝")) ||
                (page.contains("转出详情") && page.contains("从哪转出:余利宝")) ||
                (page.contains("收益详情") &&
                    (page.contains("收益发放: 余利宝") || page.contains("收益发放:余利宝"))) ||
                (page.contains("收款详情") && page.contains("当前状态")) ||
                (page.contains("账单管理") && page.contains("对此订单有疑问")) ||
                (page.contains("收支详情") && page.contains("流水号"))
        },
        rule("alipay_payment", "支付宝", setOf(ALIPAY)) { page ->
            if (page.windowClass == "com.alipay.android.msp.ui.views.MspContainerActivity" &&
                page.contains("计算中")
            ) {
                return@rule false
            }
            (page.windowClass.orEmpty() in alipayPaymentClasses &&
                (page.containsAny("支付", "付款", "交易", "账单", "收银") || page.hasAmountText())) ||
                (page.contains("支付成功") &&
                    page.containsAny("交易方式", "付款方式", "碰一下立减") &&
                    page.contains("完成")) ||
                (page.contains("完成") &&
                    page.containsAny("提现成功", "转出中，提现申请已提交") &&
                    page.contains("提现金额")) ||
                (page.containsAny("向商家付钱", "向商家付款") &&
                    page.containsAny("点击可查看付款码数字", "二维码收款")) ||
                (page.contains("还款信用卡") &&
                    page.contains("还款金额") && page.contains("银行处理中"))
        },

        // ---------------- 云闪付 ----------------
        rule("unionpay_bill", "云闪付", setOf(UNIONPAY)) { page ->
            page.containsAny("订单详情", "交易详情", "账单详情", "云闪付交易详情", "银联交易详情") ||
                (page.containsAll("当前状态", "金额", "时间")) ||
                (page.containsAll("卡号", "交易时间", "交易类别")) ||
                (page.containsAll("商户名称", "卡号", "时间")) ||
                (page.containsAll("转出成功", "创建时间"))
        },
        rule("unionpay_payment", "云闪付", setOf(UNIONPAY)) { page ->
            page.windowClass == "com.unionpay.activity.payment.UPActivityScan" ||
                page.windowClass == "com.unionpay.activity.payment.UPActivityPaymentQrCodeOut" ||
                (page.contains("支付成功") && page.contains("付款方式")) ||
                (page.containsAll("订单信息", "付款方式", "¥"))
        },

        // ---------------- 京东 ----------------
        rule("jd_bill", "京东", setOf(JD, JD_FINANCE, JD_WAIMAI)) { page ->
            page.contains("账单详情") ||
                (page.contains("服务详情") && page.contains("交易成功") &&
                    page.containsAny("支付方式", "付款方式", "先享后付", "白条", "京东平台商户"))
        },
        rule("jd_payment", "京东", setOf(JD, JD_WAIMAI)) { page ->
            page.size >= 3 &&
                page.contains("查看订单") &&
                !page.contains("订单编号") &&
                (page.windowClass.orEmpty() in jdCashierClasses ||
                    page.containsAny("付款成功", "支付成功", "下单成功"))
        },

        // ---------------- 美团系 ----------------
        rule("meituan_bill", "美团", meituanPackages) { page ->
            if (page.size < 3 || page.last() == "美团钱包" || page.contains("钱包小秘书")) {
                return@rule false
            }
            page.exactAny("账单详情", "交易详情") ||
                (page.exact("交易类型") && page.exact("单号") && page.exact("时间")) ||
                ((page.exact("支付成功") || page.contains("支付成功 ¥") || page.contains("交易成功 ¥")) &&
                    !page.exact("订单跟踪")) ||
                (page.exact("支付方式") && page.exact("交易成功") &&
                    page.exact("单号") && page.exact("时间")) ||
                page.exact("还款成功")
        },

        // ---------------- 拼多多 ----------------
        rule("pdd_bill", "拼多多", setOf(PDD)) { page ->
            page.exactAny("账单详情", "充值成功", "提现发起成功")
        },

        // ---------------- 淘宝 / 天猫 ----------------
        rule("taobao_payment_end", "淘宝", setOf(TAOBAO, TMALL)) { page ->
            (page.exact("支付成功") && page.exactAny("查看订单", "返回首页")) ||
                page.exactAny("正在校验", "人脸检测中", "请输入支付密码") ||
                (page.exact("正在加载中") && page.exact("请稍后...") && page.size <= 8) ||
                (page.lastIsAmount() &&
                    page.exactAny("支付宝账号", "云闪付") &&
                    page.exactAny("付款成功", "正在付款..."))
        },
        rule("taobao_payment_start", "淘宝", setOf(TAOBAO, TMALL)) { page ->
            page.size >= 3 &&
                ((page.exact("账号") && page.exactAny("交易方式", "付款方式")) ||
                    (page.lastIsAmount() && page.exactAny("支付宝账号", "云闪付"))) &&
                page.exactAny("确认交易", "确认付款")
        },

        // ---------------- 抖音 ----------------
        rule("douyin_bill", "抖音", emptySet()) { page ->
            page.exactAny("消费详情", "赔付详情", "账单详情") ||
                (page.exact("还款详情") && page.exact("抖音月付")) ||
                (page.exact("商品详情") && page.exact("处理进度")) ||
                (page.exact("退款详情") && page.exact("退款时间")) ||
                page.exact("申请电子交易凭证") ||
                page.exact("对账单有疑问") ||
                (page.exact("充值详情") && !page.contains("收益兑换"))
        },
        rule("douyin_payment", "抖音", emptySet()) { page ->
            page.size >= 3 &&
                page.contains("¥") &&
                page.exactAny("支付成功", "购买成功") &&
                page.exactAny("完成", "返回商户", "返回")
        },

        // ---------------- 数字人民币 ----------------
        rule("dcep_bill", "数字人民币", setOf(DCEP)) { page ->
            page.exact("交易详情")
        },
        rule("dcep_payment", "数字人民币", setOf(DCEP)) { page ->
            page.size >= 3 &&
                !page.exact("对此订单有疑问") &&
                page.exactAny("转钱成功", "存银行成功", "充钱包成功")
        },
    )
}

data class PageRule(
    val id: String,
    val label: String,
    private val packages: Set<String>,
    private val matchesPage: (PageContext) -> Boolean,
) {
    fun appliesTo(packageName: String): Boolean =
        if (packageName.startsWith(PaymentPageRules.DOUYIN_PREFIX)) {
            id.startsWith("douyin_")
        } else {
            packageName in packages
        }

    fun matches(page: PageContext): Boolean = matchesPage(page)
}
