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
import org.junit.jupiter.api.Test

class FixtureRowsTest {
    @Test fun generatedCsvMapsWithoutLosingEqualPayments() {
        val file = File("../../app/src/debug/assets/generated-test-bills.csv")
        val rows = file.inputStream().use(::fixtureRows)
        val book = AccountBook(1, "日常账本", createTime = 1, updateTime = 1)
        val assets = rows.map { it[ASSET]!! }.distinct().mapIndexed { i, name ->
            Asset(i + 1L, 1, name, AssetType.CASH_ACCOUNT, 0.0, createTime = 1, updateTime = 1)
        }
        val parents = mutableListOf<ParentCategory>()
        val children = mutableListOf<ChildCategory>()
        for ((key, group) in rows.groupBy { it[TYPE] to it[PARENT_CATEGORY]!! }) {
            val type = if (key.first == "收入") CategoryType.INCOME else CategoryType.EXPENSE
            val parent = ParentCategory(parents.size + 1L, key.second, type, updateTime = 1)
            parents += parent
            group.map { it[CHILD_CATEGORY]!! }.distinct().forEach { name ->
                val child = ChildCategory(children.size + 1L, parent.id, name, type, hide = type == CategoryType.INCOME, updateTime = 1)
                if (child.hide) check(DefaultIncomeCategories.isCarrier(parent, child))
                children += child
            }
        }
        val mapper = LegacyBillMapper(LegacyBillReferences(listOf(book), assets, parents, children, emptyList()), ZoneId.of("Asia/Shanghai"))
        val bills = rows.map { checkNotNull(mapper.map(it, 1).bill) { "第 ${it.line} 行映射失败" } }
        assertEquals(120, bills.size)
        assertEquals(32, bills.count { it.type == BillType.INCOME })
        assertEquals(48182.96, bills.filter { it.type == BillType.INCOME }.sumOf { it.amount }, 0.001)
        assertEquals(12031.73, bills.filter { it.type == BillType.EXPENSE }.sumOf { it.amount }, 0.001)
    }
}
