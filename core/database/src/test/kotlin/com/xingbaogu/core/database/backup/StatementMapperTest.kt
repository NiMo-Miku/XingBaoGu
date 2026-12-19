package com.xingbaogu.core.database.backup

import com.xingbaogu.core.model.enums.BillType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.ZoneId

class StatementMapperTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test fun reorderedColumnsAndSplitAmounts() {
        val batch = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("账单汇总")),
            CsvRecord(2, listOf("付款方式", "支出金额", "日期时间", "收入金额", "分类")),
            CsvRecord(3, listOf("现金", "1,002.03", "2026/2/9 7:15", null, "生活")),
            CsvRecord(4, listOf(null, null, "2026-2-10", "15.2", "利息")),
            CsvRecord(5, listOf(null, "1", "2026-2-30", null, null)),
        ), zone)
        assertEquals(2, batch.entries.size)
        assertEquals(1, batch.skipped)
        assertEquals("1002.03", batch.entries.first().amount.toPlainString())
        assertEquals(BillType.INCOME, batch.entries.last().type)
    }

    @Test fun refundTextIsNotAnAmount() {
        val batch = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("日期时间", "收支类型", "金额", "退款", "类别")),
            CsvRecord(2, listOf("2026-12-15", "收入", "1500.65", "否", "工资")),
            CsvRecord(3, listOf("2026-12-15", "支出", "12", "否", "送礼人情")),
        ), zone)
        assertEquals(2, batch.entries.size)
        assertEquals(0, batch.skipped)
        assertNull(batch.entries.first().refund)
        assertFalse(batch.entries.first().remark?.contains("退款") == true)
    }

    @Test fun reimbursementMayExceedExpenseAmount() {
        val batch = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("日期时间", "收支类型", "金额", "报销账户", "报销金额", "报销明细")),
            CsvRecord(2, listOf("2026-12-12 11:20", "支出", "-12", "好友", "12.5", "2026/12/12微信钱包到账12.5")),
        ), zone)
        assertEquals(1, batch.entries.size)
        assertEquals(0, batch.skipped)
        assertEquals("12.50", batch.entries.single().received?.toPlainString())
        assertTrue(batch.entries.single().reimbursable)
    }

    /** 微信支付账单（xlsx 导出）：表头 11 列，`金额(元)`、`收/支`、`当前状态`。 */
    @Test fun wechatStatementHeader() {
        val batch = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("微信支付账单明细")),
            CsvRecord(2, listOf("----------------------微信支付账单明细列表--------------------")),
            CsvRecord(3, listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "商户单号", "备注")),
            CsvRecord(4, listOf("2026-12-17 11:40:00", "商户消费", "福建警察学院合作食堂", "警院-匠心卤", "支出", "15", "零钱", "支付成功", "4200003236", "7895273", "/")),
            CsvRecord(5, listOf("2026-12-12 19:03:22", "肯德基-退款", "肯德基", "肯德基", "收入", "29.9", "零钱", "已全额退款", "5030330947", null, "/")),
            CsvRecord(6, listOf("2026-12-11 09:00:00", "零钱提现", "建设银行(2309)", "/", "/", "900.9", "建设银行储蓄卡(2309)", "提现已到账", "2072611", "/", "服务费¥0.90")),
        ), zone)
        assertEquals(2, batch.entries.size)
        assertEquals(1, batch.skipped)
        val expense = batch.entries.first()
        assertEquals(BillType.EXPENSE, expense.type)
        assertEquals("15.00", expense.amount.toPlainString())
        assertEquals("微信钱包", expense.asset)
        assertEquals("其他", expense.parent)
        assertTrue(expense.remark.orEmpty().contains("福建警察学院合作食堂"))
        assertTrue(expense.remark.orEmpty().contains("警院-匠心卤"))
        val refund = batch.entries.last()
        assertEquals(BillType.INCOME, refund.type)
        assertEquals("29.90", refund.amount.toPlainString())
    }

    /** 支付宝交易明细（csv 导出）：13 列含尾部空列，`交易分类`、`收/付款方式`、`交易状态`。 */
    @Test fun alipayStatementHeader() {
        val batch = StatementMapper.parse(listOf(
            CsvRecord(23, listOf("交易时间", "交易分类", "交易对方", "对方账号", "商品说明", "收/支", "金额", "收/付款方式", "交易状态", "交易订单号", "商家订单号", "备注", "")),
            CsvRecord(24, listOf("2026-12-16 22:10:57", "生活服务", "杭州企鹅科技有限公司", "czy***@qiekj.com", "企鹅共享", "支出", "1.50", "账户余额(个人余额)", "交易成功", "2026121623", "11012026", "", "")),
            CsvRecord(25, listOf("2026-11-24 12:34:52", "退款", "抖音生活服务商家", "cds***@bytedance.com", "退款-烤鸭", "不计收支", "9.90", "账户余额(个人余额)", "退款成功", "2026112423", "20010526", "", "")),
            CsvRecord(26, listOf("2026-11-24 12:34:10", "餐饮美食", "抖音生活服务商家", "cds***@bytedance.com", "烤鸭", "支出", "9.90", "账户余额(个人余额)", "交易关闭", "2026112423", "20010526", "", "")),
        ), zone)
        assertEquals(1, batch.entries.size)
        assertEquals(2, batch.skipped)
        val entry = batch.entries.single()
        assertEquals(BillType.EXPENSE, entry.type)
        assertEquals("1.50", entry.amount.toPlainString())
        assertEquals("生活服务", entry.parent)
        assertEquals("支付宝", entry.asset)
        assertTrue(entry.remark.orEmpty().contains("杭州企鹅科技有限公司"))
        assertTrue(entry.remark.orEmpty().contains("企鹅共享"))
    }

    /** 支付方式自动归到预设账户：零钱通/余额宝、银行卡保留原名、带 & 的优惠后缀取前段。 */
    @Test fun platformAccountMapping() {
        val wechat = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("微信支付账单明细")),
            CsvRecord(2, listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "商户单号", "备注")),
            CsvRecord(3, listOf("2026-12-10 10:00:00", "转账", "某人", "转账", "支出", "10", "零钱通", "支付成功", "1", "1", "/")),
            CsvRecord(4, listOf("2026-12-10 10:01:00", "转账", "某人", "转账", "支出", "20", "建设银行储蓄卡(2309)", "支付成功", "2", "2", "/")),
        ), zone)
        assertEquals(listOf("零钱通", "建设银行储蓄卡(2309)"), wechat.entries.map { it.asset })

        val alipay = StatementMapper.parse(listOf(
            CsvRecord(1, listOf("支付宝交易明细")),
            CsvRecord(2, listOf("交易时间", "交易分类", "交易对方", "对方账号", "商品说明", "收/支", "金额", "收/付款方式", "交易状态", "交易订单号", "商家订单号", "备注", "")),
            CsvRecord(3, listOf("2026-12-10 10:00:00", "餐饮美食", "某店", "-", "饭", "支出", "10", "账户余额&碰一下立减", "交易成功", "1", "1", "", "")),
            CsvRecord(4, listOf("2026-12-10 10:01:00", "餐饮美食", "某店", "-", "饭", "支出", "20", "福建农信储蓄卡(5027)", "交易成功", "2", "2", "", "")),
            CsvRecord(5, listOf("2026-12-10 10:02:00", "餐饮美食", "某店", "-", "饭", "支出", "30", "余额宝", "交易成功", "3", "3", "", "")),
        ), zone)
        assertEquals(listOf("支付宝", "福建农信储蓄卡(5027)", "余额宝"), alipay.entries.map { it.asset })
    }
}
