package com.xingbaogu.core.database.seed

import com.xingbaogu.core.database.importer.LegacyBillColumn.*
import com.xingbaogu.core.database.importer.LegacyBillMapper
import com.xingbaogu.core.database.importer.LegacyBillReferences
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.bill.DefaultIncomeCategories
import java.io.File
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 调试种子面对「样本分类与内置分类不一致」时的行为，默认分类与 DefaultDataSeeder 保持一致。 */
class MissingFixtureCategoriesTest {
    private val expense = mapOf(
        "食品餐饮" to "早餐 午餐 晚餐 饮料酒水 休闲零食 生鲜食品 请客吃饭 粮油调味",
        "购物消费" to "Steam 日常家居 个护美妆 手机数码 虚拟充值 生活电器 配饰腕表 母婴玩具 服饰运动 宠物用品 办公用品 装修装饰",
        "出行交通" to "共享单车 打车 公共交通 停车费 加油 火车 飞机 保养修车",
        "休闲娱乐" to "旅游度假 电影唱歌 运动健身 足浴按摩 棋牌桌游 酒吧 演出",
        "居家生活" to "洗衣服 理发 洗澡 话费宽带 电费 水费 燃气费 物业费 房租还贷 车位费 家政清洁",
        "文化教育" to "打印 学费 书报杂志 培训考试",
        "送礼人情" to "孝敬长辈 礼物 借出 红包 打赏",
        "健康医疗" to "滋补保健 医院 买药",
        "其他" to "校园卡充值 对账 罚款赔偿 理财支出 慈善捐助",
    )

    private fun seeded(): Pair<List<ParentCategory>, List<ChildCategory>> {
        val parents = mutableListOf<ParentCategory>()
        val children = mutableListOf<ChildCategory>()
        fun child(parent: ParentCategory, name: String, hidden: Boolean = false) {
            children += ChildCategory(children.size + 1L, parent.id, name, parent.type, hide = hidden, updateTime = 1)
        }
        for ((name, kids) in expense) {
            val parent = ParentCategory(parents.size + 1L, name, CategoryType.EXPENSE, updateTime = 1).also(parents::add)
            kids.split(' ').forEach { child(parent, it) }
        }
        for (name in DefaultIncomeCategories.names) {
            val parent = ParentCategory(parents.size + 1L, name, CategoryType.INCOME, updateTime = 1).also(parents::add)
            child(parent, name, hidden = true)
        }
        return parents to children
    }

    @Test fun `sample categories are folded into built-ins or listed for creation`() {
        val rows = File("../../app/src/debug/assets/generated-test-bills.csv").inputStream().use(::fixtureRows)
        val (parents, children) = seeded()
        val sample = resolveFixtureRows(rows, parents, children)
        val missing = missingFixtureCategories(sample, parents, children)

        val created = missing.filter { it.newParent }.map { it.parent }
        // 「医疗健康」「交通出行」有同义词，不该变成新的一级分类；「学习」对不上，需要补建。
        assertEquals(listOf("学习"), created)
        val pairs = missing.map { it.parent to it.child }
        assertFalse(pairs.any { it.first == "医疗健康" || it.first == "交通出行" })
        assertTrue("健康医疗" to "药品" in pairs)
        assertTrue("出行交通" to "打车" !in pairs) // 样本的打车已存在，不重复建
        assertTrue("购物消费" to "数码" !in pairs) // 「数码」按包含关系归到「手机数码」
        assertTrue("休闲娱乐" to "电影" !in pairs) // 「电影」归到「电影唱歌」
        assertTrue("居家生活" to "房租" !in pairs) // 「房租」归到「房租还贷」
        assertTrue("购物消费" to "日用百货" in pairs) // 对不上的保留原名并补建
        assertTrue("休闲娱乐" to "游戏" in pairs)
        assertTrue(missing.filter { it.child == "未细分" }.all { it.hiddenChild })
    }

    @Test fun `with the created categories every sample row maps`() {
        val rows = File("../../app/src/debug/assets/generated-test-bills.csv").inputStream().use(::fixtureRows)
        val (seededParents, seededChildren) = seeded()
        val sample = resolveFixtureRows(rows, seededParents, seededChildren)
        val parents = seededParents.toMutableList()
        val children = seededChildren.toMutableList()
        for (missing in missingFixtureCategories(sample, seededParents, seededChildren)) {
            val parent = if (!missing.newParent) parents.first { it.type == missing.type && it.name == missing.parent } else {
                ParentCategory(parents.size + 1L, missing.parent, missing.type, updateTime = 1).also(parents::add)
            }
            if (missing.child.isNotEmpty()) {
                children += ChildCategory(children.size + 1L, parent.id, missing.child, missing.type, hide = missing.hiddenChild, updateTime = 1)
            }
        }
        val book = AccountBook(1, "日常账本", createTime = 1, updateTime = 1)
        val assets = rows.map { it[ASSET]!! }.distinct().mapIndexed { i, name ->
            Asset(i + 1L, 1, name, AssetType.CASH_ACCOUNT, 0.0, createTime = 1, updateTime = 1)
        }
        val mapper = LegacyBillMapper(LegacyBillReferences(listOf(book), assets, parents, children, emptyList()), ZoneId.of("Asia/Shanghai"))
        val unmapped = sample.filter { mapper.map(it, 1).bill == null }
        assertTrue(unmapped.isEmpty()) { "仍有映射不了的行：${unmapped.map { it.line }}" }
        assertEquals(120, sample.size)
        assertEquals(120, sample.count { mapper.map(it, 1).bill != null })
    }
}
