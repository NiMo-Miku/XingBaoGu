package com.xingbaogu.core.database.seed

import androidx.room.withTransaction
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.AccountBookEntity
import com.xingbaogu.core.database.entity.AssetEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ConfigEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity
import com.xingbaogu.core.database.entity.StatisticsSettingEntity
import com.xingbaogu.core.database.entity.ThemeEntity
import com.xingbaogu.domain.usecase.bill.DefaultIncomeCategories
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.REFUND_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.REFUND_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_NAME
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.CategoryType

internal class DefaultDataSeeder(private val database: XingbaoguDatabase) {
    /** The singleton config marks completed initialization, including after user deletions. */
    suspend fun seed(now: Long) = database.withTransaction {
        if (database.configDao().get() != null) {
            ensureSystemCategories(now)
            return@withTransaction
        }

        seedLedger(now)
        val themeId = database.themeDao().getById(1L)?.id ?: database.themeDao().insert(defaultTheme(now))
        database.statisticsSettingDao().insertIfMissing(StatisticsSettingEntity(updateTime = now))
        database.configDao().insertIfMissing(
            ConfigEntity(themeId = themeId, firstLaunchTime = now, updateTime = now),
        )
        Unit
    }

    /** Reset only bookkeeping tables. Do not reuse old IDs or reset device/network settings. */
    suspend fun resetLedger(now: Long) = database.withTransaction {
        val sql = database.openHelper.writableDatabase
        for (table in listOf("debt_repayment", "debt", "asset_interest", "asset_income", "asset_history", "category_account_habit",
            "transfer_habit", "subscription", "cycle", "budget", "bill", "transfer", "asset", "tag",
            "child_category", "parent_category", "account_book")) {
            sql.execSQL("DELETE FROM `$table`")
        }
        seedLedger(now)
    }

    private suspend fun seedLedger(now: Long) {
        if (!database.bookDao().hasAny()) {
            val bookId = database.bookDao().insert(
                AccountBookEntity(name = "日常账本", createTime = now, updateTime = now),
            )
            database.assetDao().insert(
                AssetEntity(
                    bookId = bookId, name = "现金", type = AssetType.CASH_ACCOUNT.code, balance = 0.0,
                    createTime = now, updateTime = now,
                ),
            )
            // “无账户”作为真实账户存在，便于不带账户记账；不计入总资产。
            database.assetDao().insert(
                AssetEntity(
                    bookId = bookId, name = "无账户", type = AssetType.CASH_ACCOUNT.code, balance = 0.0,
                    intoTotalAsset = false, createTime = now, updateTime = now,
                ),
            )
        }
        if (database.categoryDao().listParents(includeHidden = true).isEmpty()) {
            seedDefaultCategories(now)
        }
        ensureSystemCategories(now)
    }

    /** 默认分类：支出分类清单（一级 → 二级）。 */
    private val defaultExpenseCategories: List<Pair<String, List<String>>> = listOf(
        "食品餐饮" to listOf("早餐", "午餐", "晚餐", "饮料酒水", "休闲零食", "生鲜食品", "请客吃饭", "粮油调味"),
        "购物消费" to listOf(
            "Steam", "日常家居", "个护美妆", "手机数码", "虚拟充值", "生活电器",
            "配饰腕表", "母婴玩具", "服饰运动", "宠物用品", "办公用品", "装修装饰",
        ),
        "出行交通" to listOf("共享单车", "打车", "公共交通", "停车费", "加油", "火车", "飞机", "保养修车"),
        "休闲娱乐" to listOf("旅游度假", "电影唱歌", "运动健身", "足浴按摩", "棋牌桌游", "酒吧", "演出"),
        "居家生活" to listOf(
            "洗衣服", "理发", "洗澡", "话费宽带", "电费", "水费",
            "燃气费", "物业费", "房租还贷", "车位费", "家政清洁",
        ),
        "文化教育" to listOf("打印", "学费", "书报杂志", "培训考试"),
        "送礼人情" to listOf("孝敬长辈", "礼物", "借出", "红包", "打赏"),
        "健康医疗" to listOf("滋补保健", "医院", "买药"),
        "其他" to listOf("校园卡充值", "对账", "罚款赔偿", "理财支出", "慈善捐助"),
    )

    /**
     * 仅供系统账单使用的隐藏分类：报销入账、退款入账、借贷及其还款。
     * 新装、升级和清空账本统一按需补齐。
     */
    private val systemCategories: List<Triple<CategoryType, String, String>> = listOf(
        Triple(CategoryType.INCOME, REIMBURSEMENT_CATEGORY_NAME, REIMBURSEMENT_CATEGORY_CHILD_NAME),
        Triple(CategoryType.INCOME, REFUND_CATEGORY_NAME, REFUND_CATEGORY_CHILD_NAME),
        Triple(CategoryType.EXPENSE, DEBT_LEND_CATEGORY_NAME, DEBT_LEND_CATEGORY_CHILD_NAME),
        Triple(CategoryType.INCOME, DEBT_BORROW_CATEGORY_NAME, DEBT_BORROW_CATEGORY_CHILD_NAME),
        Triple(CategoryType.INCOME, DEBT_REPAY_IN_CATEGORY_NAME, DEBT_REPAY_IN_CATEGORY_CHILD_NAME),
        Triple(CategoryType.EXPENSE, DEBT_REPAY_OUT_CATEGORY_NAME, DEBT_REPAY_OUT_CATEGORY_CHILD_NAME),
    )

    private suspend fun ensureSystemCategories(now: Long) {
        val categories = database.categoryDao()
        val parents = categories.listParents(includeHidden = true).filter { it.hide }
            .associateBy { it.type to it.name }
        val children = categories.listChildren(includeHidden = true).filter { it.hide }
            .map { Triple(it.parentId, it.type, it.name) }.toSet()
        for ((type, parentName, childName) in systemCategories) {
            val parent = parents[type.code to parentName]
            if (parent == null) {
                seedCategory(parentName, childName, type, now, hidden = true)
                continue
            }
            if (Triple(parent.id, type.code, childName) !in children) {
                categories.insertChild(
                    ChildCategoryEntity(
                        parentId = parent.id, name = childName, type = type.code, hide = true, updateTime = now,
                    ),
                )
            }
        }
    }

    private suspend fun seedDefaultCategories(now: Long) {
        defaultExpenseCategories.forEach { (parent, children) ->
            val parentId = database.categoryDao().insertParent(
                ParentCategoryEntity(name = parent, type = CategoryType.EXPENSE.code, updateTime = now),
            )
            children.forEach { child ->
                database.categoryDao().insertChild(
                    ChildCategoryEntity(parentId = parentId, name = child, type = CategoryType.EXPENSE.code, updateTime = now),
                )
            }
        }
        // 收入分类清单：无二级，以同名子类承载以保持结构一致。
        DefaultIncomeCategories.names.forEach { name ->
            // 收入分类无二级：同名子类仅作为落库载体，隐藏子类但不隐藏一级。
            seedCategory(name, name, CategoryType.INCOME, now, childHidden = true)
        }
    }

    private suspend fun seedCategory(
        parent: String,
        child: String,
        type: CategoryType,
        now: Long,
        hidden: Boolean = false,
        childHidden: Boolean = false,
    ) {
        val parentId = database.categoryDao().insertParent(
            ParentCategoryEntity(name = parent, type = type.code, hide = hidden, updateTime = now),
        )
        database.categoryDao().insertChild(
            ChildCategoryEntity(parentId = parentId, name = child, type = type.code, hide = hidden || childHidden, updateTime = now),
        )
    }

    private fun defaultTheme(now: Long) = ThemeEntity(
        id = 1L,
        name = "CRT",
        isBuiltIn = true,
        colorPrimary = 0xFF306253.toInt(),
        colorSecondary = 0xFF596447.toInt(),
        colorBackground = 0xFFF7F9F2.toInt(),
        colorSurface = 0xFFFFFFFF.toInt(),
        colorTextPrimary = 0xFF202720.toInt(),
        colorTextSecondary = 0xFF545F56.toInt(),
        colorIncome = 0xFF257154.toInt(),
        colorExpense = 0xFFA23E39.toInt(),
        colorTransfer = 0xFF405E83.toInt(),
        updateTime = now,
    )
}
