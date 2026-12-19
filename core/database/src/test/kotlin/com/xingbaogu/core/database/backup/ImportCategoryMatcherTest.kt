package com.xingbaogu.core.database.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ImportCategoryMatcherTest {
    private val catalog = ImportCategoryMatcher.Catalog(mapOf(
        "食品餐饮" to listOf("早餐", "午餐", "晚餐", "饮料酒水"),
        "出行交通" to listOf("共享单车", "打车", "公共交通", "加油"),
        "购物消费" to listOf("手机数码", "服饰运动"),
        "居家生活" to listOf("话费宽带", "电费", "水费"),
        "其他" to listOf("对账"),
    ))

    private fun resolve(parent: String, child: String? = null, remark: String? = null) =
        ImportCategoryMatcher.resolve(parent, child, remark, catalog)

    @Test fun synonymMapsToExistingParent() {
        assertEquals("食品餐饮", resolve("餐饮美食").parent)
        assertEquals("出行交通", resolve("交通出行").parent)
    }

    @Test fun fuzzyMatchesParentAndChildNames() {
        assertEquals("食品餐饮", resolve("食品餐饮 ").parent)
        assertEquals("食品餐饮", resolve("食品餐饮x", null).parent) // 多一个字符仍按相似度归入
        assertEquals("出行交通", resolve("打车出行").parent)
    }

    @Test fun childMatchesUnderRemappedParentOrIsDropped() {
        assertEquals("饮料酒水", resolve("餐饮美食", "饮料酒水").child)
        assertNull(resolve("交通出行", "衣服").child)
        assertEquals("衣服", resolve("购物消费", "衣服").child)
    }

    @Test fun unknownCategoryIsKeptForAutoCreation() {
        val resolved = resolve("宠物用品", "猫粮")
        assertEquals("宠物用品", resolved.parent)
        assertEquals("猫粮", resolved.child)
    }

    @Test fun wechatRowsWithoutCategoryGuessFromRemark() {
        val remark = "商户消费\n肯德基\n肯德基\n警院-匠心卤"
        assertEquals("食品餐饮", resolve("其他", remark = remark).parent)
        assertEquals("出行交通", resolve("其他", remark = "滴滴出行\n快车\n行程费").parent)
        assertEquals("其他", resolve("其他", remark = "某商户\n无关键词").parent)
    }

    @Test fun synonymOnlyAppliesWhenTargetExists() {
        val small = ImportCategoryMatcher.Catalog(mapOf("出行交通" to emptyList()))
        assertEquals("餐饮美食", ImportCategoryMatcher.resolve("餐饮美食", null, null, small).parent)
    }

    @Test fun similarityIsSymmetricAndBounded() {
        assertEquals(1.0, ImportCategoryMatcher.similarity("abc", "abc"), 1e-9)
        assertEquals(0.0, ImportCategoryMatcher.similarity("", "abc"), 1e-9)
        assertEquals(0.0, ImportCategoryMatcher.similarity("ab", "cd"), 1e-9)
        assertEquals(2.0 / 3, ImportCategoryMatcher.similarity("ab", "acb"), 1e-9)
        assertEquals(0.8, ImportCategoryMatcher.similarity("打车出行", "打车"), 1e-9)
    }
}
