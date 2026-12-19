package com.xingbaogu.core.database.importer

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.DocumentGateway
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

internal class FakeLegacyStore : LegacyImportStore {
    private val book = AccountBook(1, "测试账本", createTime = 1, updateTime = 1)
    private val otherBook = AccountBook(2, "其他账本", createTime = 1, updateTime = 1)
    private val asset = Asset(1, book.id, "测试零钱", AssetType.CASH_ACCOUNT, 0.0, createTime = 1, updateTime = 1)
    private val otherAsset = Asset(2, otherBook.id, "其他账本账户", AssetType.CASH_ACCOUNT, 0.0, createTime = 1, updateTime = 1)
    private val expenseParent = ParentCategory(1, "测试支出", CategoryType.EXPENSE, updateTime = 1)
    private val incomeParent = ParentCategory(2, "测试收入", CategoryType.INCOME, updateTime = 1)
    private val expenseChild = ChildCategory(1, expenseParent.id, "公交", CategoryType.EXPENSE, updateTime = 1)
    private val incomeChild = ChildCategory(2, incomeParent.id, "奖金", CategoryType.INCOME, updateTime = 1)
    private val tags = listOf(Tag(7, "通勤", 0, updateTime = 1))

    val bills = mutableListOf<Bill>()
    var balance = 0.0
    var transactions = 0
    var writeAttempts = 0
    var failAfter: Int? = null
    var generation = 0L

    override suspend fun <T> inTransaction(block: suspend LegacyImportTransaction.() -> T): T {
        transactions++
        val oldBills = bills.toList()
        val oldBalance = balance
        try {
            val scope = object : LegacyImportTransaction {
                override val databaseGeneration = generation

                override suspend fun references() = LegacyBillReferences(
                    listOf(book, otherBook), listOf(asset, otherAsset), listOf(expenseParent, incomeParent),
                    listOf(expenseChild, incomeChild), tags,
                )

                override suspend fun contains(fingerprint: LegacyBillFingerprint) =
                    bills.any { LegacyBillFingerprint(it) == fingerprint }

                override suspend fun insert(bill: Bill, timestamp: Long) {
                    writeAttempts++
                    failAfter?.let { check(writeAttempts <= it) { "synthetic write failure" } }
                    bills += bill
                    balance += if (bill.type == BillType.EXPENSE) -bill.amount else bill.amount
                }
            }
            return scope.block()
        } catch (failure: Throwable) {
            bills.clear()
            bills += oldBills
            balance = oldBalance
            throw failure
        }
    }
}

internal class FixtureDocuments : DocumentGateway {
    var bytes: ByteArray = ByteArray(0)
    var closed = false

    override suspend fun <T> withInput(documentId: String, read: suspend (InputStream) -> Result<T>): Result<T> =
        ByteArrayInputStream(bytes).use { input ->
            read(input).also { closed = true }
        }

    override suspend fun <T> withOutput(documentId: String, write: suspend (OutputStream) -> Result<T>): Result<T> =
        error("not used")
}
