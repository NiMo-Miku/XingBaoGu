package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.entity.TagEntity
import com.xingbaogu.core.database.entity.TransferEntity
import com.xingbaogu.core.database.repository.RoomBillRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_NAME
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerTag
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.usecase.bill.GetBillDetailUseCase
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class LedgerPagingTest {
    private lateinit var db: XingbaoguDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, XingbaoguDatabase::class.java,
        ).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun defaultPageAndCursorHandleTiesWithinAndBetweenEntryKinds() = runBlocking {
        val row = bill()
        val transfer = transfer(row)
        val billIds = List(51) { db.billDao().insert(row) }
        val transferIds = List(2) { db.transferDao().insert(transfer) }
        val olderBill = db.billDao().insert(row.copy(time = row.time - 1))
        val get = GetBillsUseCase(RoomBillRepository(db))
        val query = BillQuery(row.bookId)
        val first = get(query).value()
        assertEquals(50, first.items.size)
        assertEquals(billIds.reversed().take(50), first.items.map { it.entryId.id })
        val small = query.copy(pageSize = 1)
        val sameSize = get(query, first.nextCursor).value()
        assertEquals(listOf(
            LedgerEntryId(LedgerEntryKind.BILL, billIds.first()),
            LedgerEntryId(LedgerEntryKind.TRANSFER, transferIds.last()),
            LedgerEntryId(LedgerEntryKind.TRANSFER, transferIds.first()),
            LedgerEntryId(LedgerEntryKind.BILL, olderBill),
        ), sameSize.items.map { it.entryId })
        assertNull(sameSize.nextCursor)
        val expected = (billIds.reversed().map { LedgerEntryId(LedgerEntryKind.BILL, it) } +
            transferIds.reversed().map { LedgerEntryId(LedgerEntryKind.TRANSFER, it) } +
            LedgerEntryId(LedgerEntryKind.BILL, olderBill))
        var cursor: com.xingbaogu.core.model.bill.LedgerCursor? = null
        for (id in expected) {
            val page = get(small, cursor).value()
            assertEquals(id, page.items.single().entryId)
            cursor = page.nextCursor
        }
        assertNull(cursor)
    }

    @Test
    fun reimbursementBillsRemainInLedgerAndExpenseFiltersFindEligibleRows() = runBlocking {
        val original = bill().copy(reimbursable = true, remark = "早午餐")
        val expenseId = db.billDao().insert(original)
        val reimbursedExpenseId = db.billDao().insert(original.copy(id = 0, time = original.time - 1))
        val incomeParentId = db.categoryDao().insertParent(
            com.xingbaogu.core.database.entity.ParentCategoryEntity(
                name = REIMBURSEMENT_CATEGORY_NAME,
                type = com.xingbaogu.core.model.enums.CategoryType.INCOME.code,
                hide = true,
                updateTime = 1,
            ),
        )
        val incomeChildId = db.categoryDao().insertChild(
            com.xingbaogu.core.database.entity.ChildCategoryEntity(
                parentId = incomeParentId,
                name = REIMBURSEMENT_CATEGORY_CHILD_NAME,
                type = com.xingbaogu.core.model.enums.CategoryType.INCOME.code,
                hide = true,
                updateTime = 1,
            ),
        )
        val incomeId = db.billDao().insert(
            original.copy(
                id = 0,
                type = BillType.INCOME.code,
                parentCategoryId = incomeParentId,
                childCategoryId = incomeChildId,
                amount = 4.0,
                time = 101,
            ),
        )
        db.billDao().update(
            original.copy(
                id = reimbursedExpenseId,
                reimbursed = true,
                reimbursementAmount = 4.0,
                reimbursementAssetId = original.assetId,
                reimbursementBillId = incomeId,
                reimbursedAt = 101,
            ),
        )

        val get = GetBillsUseCase(RoomBillRepository(db))
        val pending = get(BillQuery(original.bookId, type = LedgerDisplayType.EXPENSE, reimbursableOnly = true))
            .value().items.map { it.entryId.id }
        val done = get(BillQuery(original.bookId, type = LedgerDisplayType.EXPENSE, reimbursedOnly = true))
            .value().items.map { it.entryId.id }
        val allItems = get(BillQuery(original.bookId)).value().items
        val ledger = allItems.map { it.entryId.id }
        val reimbursement = allItems.filterIsInstance<com.xingbaogu.core.model.bill.LedgerItem.Bill>()
            .single { it.bill.id == incomeId }

        assertEquals(listOf(expenseId, reimbursedExpenseId), pending)
        assertEquals(listOf(reimbursedExpenseId), done)
        assertEquals(listOf(incomeId, expenseId, reimbursedExpenseId), ledger)
        assertEquals(reimbursedExpenseId, reimbursement.reimbursementSource?.billId)
        assertEquals("早午餐", reimbursement.reimbursementSource?.title)
    }

    @Test
    fun filtersMatchExactTagsAndHalfOpenRangeAndDetailUsesCurrentRelations() = runBlocking {
        val row = bill()
        val transfer = transfer(row)
        val matching = db.billDao().insert(row.copy(tagIds = listOf(1), remark = "Report 100%"))
        db.billDao().insert(row.copy(tagIds = listOf(11), remark = "Report 100%"))
        db.billDao().insert(row.copy(tagIds = listOf(1), remark = "Report 100%", time = row.time + 1))
        val transferId = db.transferDao().insert(transfer.copy(tagIds = listOf(1), remark = "report 100%"))
        db.tagDao().insert(TagEntity(id = 1, name = "tag", color = 0, updateTime = 0))
        val repo = RoomBillRepository(db)
        val get = GetBillsUseCase(repo)
        val filter = BillQuery(row.bookId, range = TimeRange(row.time, row.time + 1), tagId = 1, keyword = "100%")
        val matchBill = LedgerEntryId(LedgerEntryKind.BILL, matching)
        val matchTransfer = LedgerEntryId(LedgerEntryKind.TRANSFER, transferId)
        assertEquals(listOf(matchBill, matchTransfer), get(filter).value().items.map { it.entryId })
        assertEquals(matchBill, get(filter.copy(parentCategoryId = row.parentCategoryId)).value().items.single().entryId)
        assertEquals(matchTransfer, get(filter.copy(assetId = transfer.toAssetId, type = LedgerDisplayType.TRANSFER))
            .value().items.single().entryId)
        val detail = GetBillDetailUseCase(repo)
        assertEquals(listOf(LedgerTag(1, "tag")), detail(matchBill).first().value()?.tags)
        db.tagDao().update(db.tagDao().list().single().copy(name = "renamed"))
        assertEquals(listOf(LedgerTag(1, "renamed")), detail(matchTransfer).first().value()?.tags)
        db.billDao().deleteById(matching)
        assertNull(detail(matchBill).first().value())
    }

    @Test
    fun parentOnlyFilterSeparatesNullChildFromUnsetFilter() = runBlocking {
        val row = bill()
        val childId = db.billDao().insert(row)
        val parentOnlyId = db.billDao().insert(row.copy(id = 0, childCategoryId = null))
        val get = GetBillsUseCase(RoomBillRepository(db))
        assertEquals(setOf(childId, parentOnlyId), get(BillQuery(row.bookId, parentCategoryId = row.parentCategoryId)).value().items.map { it.entryId.id }.toSet())
        val onlyParent = get(BillQuery(row.bookId, parentCategoryId = row.parentCategoryId, parentOnlyCategory = true)).value().items
        assertEquals(listOf(parentOnlyId), onlyParent.map { it.entryId.id })
        assertEquals("仅一级", onlyParent.single().let { (it as com.xingbaogu.core.model.bill.LedgerItem.Bill).childCategoryName })
    }

    @Test
    fun csvRoundTripsNullChildAsAnEmptyField() {
        val parentOnly = com.xingbaogu.core.model.Bill(
            bookId = 1, type = BillType.EXPENSE, amount = 3.0, assetId = 2,
            parentCategoryId = 4, childCategoryId = null, time = 5, createTime = 6, updateTime = 6,
        )
        val output = java.io.ByteArrayOutputStream()
        val writer = com.xingbaogu.core.database.backup.CsvLedgerCodec.writer(output)
        com.xingbaogu.core.database.backup.CsvLedgerCodec.write(
            writer,
            com.xingbaogu.core.model.bill.LedgerItem.Bill(parentOnly, "cash", "food", "僅一级"),
        )
        writer.close()
        val input = com.xingbaogu.core.database.backup.CsvLedgerCodec.reader(output.toByteArray().inputStream())
        val decoded = com.xingbaogu.core.database.backup.CsvLedgerCodec.decode(checkNotNull(input.read()), 10)
            as com.xingbaogu.core.model.bill.LedgerItem.Bill
        assertNull(decoded.bill.childCategoryId)
        assertEquals(4L, decoded.bill.parentCategoryId)
    }

    private suspend fun bill(): BillEntity {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val category = db.categoryDao().listChildren(type = BillType.EXPENSE.code).first()
        val cash = db.assetDao().list(book.id).first { it.name == "现金" }
        return BillEntity(bookId = book.id, type = BillType.EXPENSE.code, amount = 10.0,
            assetId = cash.id, parentCategoryId = category.parentId,
            childCategoryId = category.id, time = 100, createTime = 1, updateTime = 1)
    }

    private suspend fun transfer(row: BillEntity): TransferEntity {
        val dao = db.assetDao()
        val to = dao.insert(checkNotNull(dao.getById(row.assetId)).copy(id = 0, name = "second"))
        return TransferEntity(bookId = row.bookId, fromAssetId = row.assetId, toAssetId = to,
            fromAmount = 3.0, toAmount = 3.0, time = row.time, createTime = 1, updateTime = 1)
    }
}
