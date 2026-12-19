package com.xingbaogu.core.database.seed

import android.content.Context
import android.widget.Toast
import androidx.room.withTransaction
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.backup.ImportCategoryMatcher
import com.xingbaogu.core.database.entity.AssetEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity
import com.xingbaogu.core.database.importer.LegacyBillColumn.*
import com.xingbaogu.core.database.importer.LegacyBillColumn
import com.xingbaogu.core.database.importer.LegacyBillMapper
import com.xingbaogu.core.database.importer.LegacyBillReferences
import com.xingbaogu.core.database.importer.LegacyBillCsvRow
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.backup.ImportedLedgerRows
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE = "generated-test-bills.csv"
private const val INSTALLED = 0x58424731

/** LiveRoom 在首次查询前持有快照锁。整个重置和导入同事务，绝不单独提交清库。 */
internal suspend fun seedForBuild(context: Context, db: XingbaoguDatabase, now: Long) {
    val marker = context.noBackupFilesDir.resolve("local-ledger-v1.done")
    if (marker.exists() || SAMPLE !in context.assets.list("").orEmpty()) {
        DefaultDataSeeder(db).seed(now)
        return
    }
    try {
        val rows = context.assets.open(SAMPLE).use(::fixtureRows)
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            // 事务内标记覆盖提交后、外部标记落盘前进程退出的窗口。
            val id = sql.query("PRAGMA application_id").use { check(it.moveToFirst()); it.getInt(0) }
            if (id == INSTALLED) return@withTransaction
            check(id == 0)
            for (table in listOf("debt_repayment", "debt", "bill", "transfer", "category_account_habit", "transfer_habit", "cycle",
                "subscription", "budget", "asset_interest", "asset_income", "asset_history", "asset",
                "child_category", "parent_category", "account_book", "tag", "statistics_setting", "config", "theme")) {
                sql.execSQL("DELETE FROM `$table`")
            }
            sql.execSQL("DELETE FROM sqlite_sequence")
            DefaultDataSeeder(db).seed(now)
            val book = db.bookDao().list().single().toModel()
            val assets = db.assetDao()
            val existing = assets.list(book.id).map { it.name }
            for (name in rows.map { it[ASSET].orEmpty().trim() }.distinct() - existing.toSet()) {
                val type = when (name) {
                    "工商银行" -> AssetType.FUND_ACCOUNT
                    "花呗" -> AssetType.CREDIT_ACCOUNT
                    "饭卡" -> AssetType.RECHARGE_ACCOUNT
                    "支付宝", "微信钱包" -> AssetType.FUND_ACCOUNT
                    else -> AssetType.FUND_ACCOUNT
                }
                assets.insert(AssetEntity(bookId = book.id, name = name, type = type.code,
                    balance = 0.0, createTime = now, updateTime = now))
            }
            val categories = db.categoryDao()
            val seeded = categories.listParents().map { it.toModel() }.toMutableList()
            val seededChildren = categories.listChildren(includeHidden = true).map { it.toModel() }.toMutableList()
            // 合成样本会用到账本里没有的分类：先把样本分类名归到相近的内置分类，仍对不上的在调试账本里补建，
            // 这样首启导入不会因为一行对不上而整批失败。
            val sample = resolveFixtureRows(rows, seeded, seededChildren)
            for (missing in missingFixtureCategories(sample, seeded, seededChildren)) {
                val parent = if (!missing.newParent) seeded.first { it.type == missing.type && it.name == missing.parent } else {
                    ParentCategory(
                        id = categories.insertParent(ParentCategoryEntity(name = missing.parent, type = missing.type.code, updateTime = now)),
                        name = missing.parent, type = missing.type, updateTime = now,
                    ).also(seeded::add)
                }
                if (missing.child.isNotEmpty()) {
                    val child = ChildCategoryEntity(parentId = parent.id, name = missing.child,
                        type = missing.type.code, hide = missing.hiddenChild, updateTime = now)
                    val childId = categories.insertChild(child)
                    seededChildren += child.copy(id = childId).toModel()
                }
            }
            val parents = seeded.toList()
            rows.mapNotNull { it[TAGS]?.trim()?.takeIf(String::isNotEmpty) }.distinct().forEach {
                sql.execSQL("INSERT INTO tag(name,color,positionWeight,updateTime) VALUES(?,0,0,?)", arrayOf<Any?>(it, now))
            }
            val refs = LegacyBillReferences(listOf(book), assets.list(book.id).map { it.toModel() }, parents,
                seededChildren.toList(), db.tagDao().list().map { it.toModel() })
            val mapper = LegacyBillMapper(refs, ZoneId.systemDefault())
            RoomLedgerWriteRepository(db).inTransaction {
                // 一次性快照按原行保留同一分钟的同额消费，不按指纹误删。
                // 个别行映射不出来（日期、金额无效等）就跳过，不让整批样例失败。
                for (row in sample.asReversed()) {
                    mapper.map(row, now).bill?.let { ImportedLedgerRows.insert(this, it, now) }
                }
            }
            sql.execSQL("PRAGMA application_id = $INSTALLED")
        }
        marker.createNewFile()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, "测试账单初始化失败，未继续重置，请检查调试数据", Toast.LENGTH_LONG).show()
        }
        throw failure
    }
}

/** 样本里用到、需要在调试账本里补建的分类。 */
internal data class MissingCategory(
    val type: CategoryType,
    /** 所属一级分类名：已存在的内置分类，或待补建的新分类。 */
    val parent: String,
    /** 二级分类名；仅为待补建的一级分类时为空。 */
    val child: String,
    val hiddenChild: Boolean,
    val newParent: Boolean,
)

private fun fixtureCatalog(parents: List<ParentCategory>, children: List<ChildCategory>): ImportCategoryMatcher.Catalog {
    val parentsById = parents.associateBy { it.id }
    return ImportCategoryMatcher.Catalog(
        children.filter { !it.hide && it.parentId in parentsById }
            .groupBy { child -> parentsById.getValue(child.parentId).name }
            .mapValues { (_, list) -> list.map { it.name } },
    )
}

/**
 * 把合成样本的分类名归一化到账本已有分类，旧导入器按名称查引用，所以必须改写行里的名字：
 * - 一级分类沿用应用内导入的同一套规则（[ImportCategoryMatcher]：同义词、包含与编辑距离），如「医疗健康」→「健康医疗」；
 * - 二级分类只在该一级分类下按「完整包含」归并，如「电影」→「电影唱歌」「房租」→「房租还贷」；有歧义或对不上时保留原名。
 * 收入行不变：[com.xingbaogu.domain.usecase.bill.DefaultIncomeCategories] 约定收入一级分类用同名隐藏子类承载。
 */
internal fun resolveFixtureRows(
    rows: List<LegacyBillCsvRow>,
    parents: List<ParentCategory>,
    children: List<ChildCategory>,
): List<LegacyBillCsvRow> {
    val catalog = fixtureCatalog(parents, children)
    val parentNames = parents.filter { it.type == CategoryType.EXPENSE }.map { it.name }
    return rows.map { row ->
        if (row[TYPE] != "支出") return@map row
        val rawParent = row[PARENT_CATEGORY].orEmpty().trim()
        val rawChild = row[CHILD_CATEGORY].orEmpty().trim()
        if (rawParent.isEmpty()) return@map row
        val resolved = ImportCategoryMatcher.resolve(rawParent, rawChild, null, catalog)
        val parent = resolved.parent
        val known = parent in parentNames
        val kids = catalog.parentsByName[parent].orEmpty()
        val child = when {
            !known -> resolved.child ?: rawChild
            rawChild.isEmpty() || rawChild in kids -> rawChild
            else -> kids.filter { it.length >= 2 && rawChild.length >= 2 && (it in rawChild || rawChild in it) }
                .singleOrNull() ?: rawChild
        }
        if (parent == rawParent && child == rawChild) return@map row
        val fields = LegacyBillColumn.entries.map { row[it] }.toMutableList()
        fields[PARENT_CATEGORY.ordinal] = parent
        fields[CHILD_CATEGORY.ordinal] = child
        LegacyBillCsvRow(row.line, fields)
    }
}

/** 归一化后账本里仍然没有的分类：缺的一级分类、二级分类（「未细分」为隐藏子类）、新收入分类的同名承载子类。 */
internal fun missingFixtureCategories(
    rows: List<LegacyBillCsvRow>,
    parents: List<ParentCategory>,
    children: List<ChildCategory>,
): List<MissingCategory> {
    val existingParents = parents.map { it.type.code to it.name }.toSet()
    val missing = LinkedHashMap<String, MissingCategory>()
    fun add(key: String, category: MissingCategory) { missing.putIfAbsent(key, category) }
    for (row in rows) {
        val type = when (row[TYPE]) {
            "支出" -> CategoryType.EXPENSE
            "收入" -> CategoryType.INCOME
            else -> continue
        }
        val parent = row[PARENT_CATEGORY].orEmpty().trim()
        val child = row[CHILD_CATEGORY].orEmpty().trim()
        if (parent.isEmpty()) continue
        val newParent = (type.code to parent) !in existingParents
        if (newParent) add("P:$parent", MissingCategory(type, parent, "", hiddenChild = false, newParent = true))
        if (type == CategoryType.INCOME) {
            // 新的收入一级分类需要同名隐藏子类承载；内置收入分类初始化时已带。
            if (newParent) add("C:$parent/$parent", MissingCategory(type, parent, parent, hiddenChild = true, newParent = false))
            continue
        }
        if (child.isEmpty()) continue
        val exists = children.any { it.type.code == type.code && it.name == child && parents.any { p -> p.id == it.parentId && p.name == parent } }
        if (!exists) add("C:$parent/$child", MissingCategory(type, parent, child, hiddenChild = child == "未细分", newParent = false))
    }
    return missing.values.toList()
}
