package com.xingbaogu.ui.uimaterial3

import com.xingbaogu.core.model.enums.AssetType

internal data class AccountPreset(
    val key: String,
    val name: String,
    val type: AssetType,
)

internal val ACCOUNT_PRESET_GROUPS: List<Pair<AssetType, List<AccountPreset>>> = listOf(
    AssetType.FUND_ACCOUNT to listOf(
        AccountPreset("bank_card", "银行卡", AssetType.FUND_ACCOUNT),
        AccountPreset("wechat_wallet", "微信钱包", AssetType.FUND_ACCOUNT),
        AccountPreset("alipay", "支付宝", AssetType.FUND_ACCOUNT),
        AccountPreset("digital_rmb", "数字人民币", AssetType.FUND_ACCOUNT),
        AccountPreset("douyin_wallet", "抖音钱包", AssetType.FUND_ACCOUNT),
        AccountPreset("jd_finance", "京东金融", AssetType.FUND_ACCOUNT),
        AccountPreset("duoduo_wallet", "多多钱包", AssetType.FUND_ACCOUNT),
        AccountPreset("qq_wallet", "QQ钱包", AssetType.FUND_ACCOUNT),
    ),
    AssetType.CREDIT_ACCOUNT to listOf(
        AccountPreset("credit_card", "信用卡", AssetType.CREDIT_ACCOUNT),
        AccountPreset("huabei", "花呗", AssetType.CREDIT_ACCOUNT),
        AccountPreset("baitiao", "白条", AssetType.CREDIT_ACCOUNT),
        AccountPreset("meituan_monthly", "美团月付", AssetType.CREDIT_ACCOUNT),
        AccountPreset("douyin_monthly", "抖音月付", AssetType.CREDIT_ACCOUNT),
        AccountPreset("jiebei", "借呗", AssetType.CREDIT_ACCOUNT),
        AccountPreset("jd_gold", "京东金条", AssetType.CREDIT_ACCOUNT),
        AccountPreset("weilidai", "微粒贷", AssetType.CREDIT_ACCOUNT),
    ),
    AssetType.RECHARGE_ACCOUNT to listOf(
        AccountPreset("member_card", "会员卡", AssetType.RECHARGE_ACCOUNT),
        AccountPreset("bus_card", "公交卡", AssetType.RECHARGE_ACCOUNT),
        AccountPreset("meal_card", "饭卡", AssetType.RECHARGE_ACCOUNT),
        AccountPreset("deposit", "押金", AssetType.RECHARGE_ACCOUNT),
    ),
    AssetType.INVESTMENT_ACCOUNT to listOf(
        AccountPreset("yuebao", "余额宝", AssetType.INVESTMENT_ACCOUNT),
        AccountPreset("lingqiantong", "零钱通", AssetType.INVESTMENT_ACCOUNT),
        AccountPreset("insurance", "保险", AssetType.INVESTMENT_ACCOUNT),
        AccountPreset("virtual_currency", "虚拟货币", AssetType.INVESTMENT_ACCOUNT),
    ),
)

internal val ACCOUNT_PRESETS: List<AccountPreset> = ACCOUNT_PRESET_GROUPS.flatMap { it.second }
