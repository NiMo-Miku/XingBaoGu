package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.core.model.habit.HabitHintStrength
import com.xingbaogu.core.model.habit.HabitSuggestion
import com.xingbaogu.core.model.habit.TransferHabit
import com.xingbaogu.domain.repository.AssetRepository
import com.xingbaogu.domain.repository.HabitRepository
import com.xingbaogu.domain.usecase.bill.LedgerFixture
import com.xingbaogu.domain.usecase.bill.success
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

internal class SuggestAssetUseCaseTest {
    private val ledger = LedgerFixture()
    private val assets = mockk<AssetRepository>()
    private val habits = mockk<HabitRepository>()
    private val suggest = SuggestAssetUseCase(habits, assets, ledger.config, now = { ledger.clock })
    private val suggestTransfer = SuggestTransferUseCase(habits, assets, ledger.config, now = { ledger.clock })

    @Test
    fun `first two entries have no prefill and third entry uses the committed history`() = runTest {
        coEvery { assets.listAssets(1, false) } answers { Result.Success(ledger.state.assets.values.toList()) }
        coEvery { habits.listCategoryHabits(2) } answers { Result.Success(ledger.state.categoryHabits.values.toList()) }
        assertNull(suggest(2, 1).success())
        val save = ledger.saveBill()
        save(ledger.bill()).success()
        assertNull(suggest(2, 1).success())
        save(ledger.bill()).success()
        assertEquals(HabitSuggestion.CategoryAccount(1, 2, ledger.clock, HabitHintStrength.STRONG), suggest(2, 1).success())
    }

    @Test
    fun `rates global history at the current time after filtering unavailable accounts`() = runTest {
        ledger.clock = 90 * 86_400_000L
        coEvery { assets.listAssets(1, false) } returns Result.Success(listOf(
            LedgerFixture.asset(1), LedgerFixture.asset(2), LedgerFixture.asset(3, hidden = true),
            LedgerFixture.asset(4, bookId = 2),
        ))
        coEvery { assets.listAssets(2, false) } returns Result.Success(listOf(LedgerFixture.asset(4, bookId = 2)))
        coEvery { habits.listCategoryHabits(2) } returns Result.Success(listOf(
            category(1, 20, 0, 100.0), category(2, 3), category(3, 8), category(4, 9), category(5, 10),
        ))
        assertEquals(HabitSuggestion.CategoryAccount(2, 3, ledger.clock, HabitHintStrength.STRONG), suggest(2, 1).success())
        assertEquals(HabitSuggestion.CategoryAccount(4, 9, ledger.clock, HabitHintStrength.STRONG), suggest(2, 2).success())
    }

    @Test
    fun `same score has a deterministic weak hint and the cold start applies to the winner`() = runTest {
        coEvery { assets.listAssets(1, false) } returns Result.Success(listOf(LedgerFixture.asset(1), LedgerFixture.asset(2)))
        coEvery { habits.listCategoryHabits(2) } returns Result.Success(listOf(category(2, 2), category(1, 2)))
        assertEquals(HabitSuggestion.CategoryAccount(1, 2, ledger.clock, HabitHintStrength.WEAK), suggest(2, 1).success())
        ledger.clock = 90 * 86_400_000L
        coEvery { habits.listCategoryHabits(2) } returns Result.Success(listOf(category(2, 2, 0), category(1, 1)))
        assertNull(suggest(2, 1).success())
    }

    @Test
    fun `disabled editing and explicit selection skip the lookup`() = runTest {
        assertNull(suggest(2, 1, manualAssetId = 9).success())
        assertNull(suggest(2, 1, userSelectedAsset = true).success())
        assertNull(suggest(2, 1, isNew = false).success())
        assertNull(suggestTransfer(1, 1, manualToAssetId = 2).success())
        assertNull(suggestTransfer(1, 1, userSelectedToAsset = true).success())
        assertNull(suggestTransfer(null, 1, isNew = false).success())
        ledger.setting = Result.Success(Config(enableHabitMemory = false, firstLaunchTime = 0, updateTime = 0))
        assertNull(suggest(2, 1).success())
        assertNull(suggestTransfer(null, 1).success())
    }

    @Test
    fun `transfer preserves a selected source excludes self and requires both accounts to be usable`() = runTest {
        coEvery { assets.listAssets(1, false) } returns Result.Success(listOf(
            LedgerFixture.asset(1), LedgerFixture.asset(2), LedgerFixture.asset(3, hidden = true),
            LedgerFixture.asset(4, bookId = 2),
        ))
        val choices = listOf(transfer(1, 2, 3), transfer(2, 1, 5), transfer(1, 1, 100), transfer(1, 3, 100), transfer(4, 2, 100))
        coEvery { habits.listTransferHabits(any()) } returns Result.Success(choices)
        assertEquals(HabitSuggestion.Transfer(1, 2, 3, ledger.clock, HabitHintStrength.STRONG), suggestTransfer(1, 1).success())
        assertEquals(HabitSuggestion.Transfer(2, 1, 5, ledger.clock, HabitHintStrength.WEAK), suggestTransfer(null, 1).success())
        assertNull(suggestTransfer(3, 1).success())
        coEvery { habits.listTransferHabits(null) } returns Result.Success(emptyList())
        assertNull(suggestTransfer(null, 1).success())
    }

    @Test
    fun `validation and upstream errors are visible and habit management uses pair keys`() = runTest {
        assertEquals(Result.Failure(AppError.VALIDATION), suggest(0, 1))
        assertEquals(Result.Failure(AppError.VALIDATION), suggestTransfer(1, 0))
        coEvery { assets.listAssets(1, false) } returns Result.Failure(AppError.CONFLICT)
        assertEquals(Result.Failure(AppError.CONFLICT), suggest(1, 1))
        val category = HabitEntry.CategoryAccount(category(1, 2), "Food", "Cash")
        val transfer = HabitEntry.Transfer(transfer(1, 2, 2), "Cash", "Bank")
        every { habits.observeHabits() } returns flowOf(Result.Success(listOf(category, transfer)))
        coEvery { habits.deleteCategoryHabit(2, 1) } returns Result.Success(Unit)
        coEvery { habits.deleteTransferHabit(1, 2) } returns Result.Failure(AppError.STORAGE)
        val manage = ManageHabitsUseCase(habits)
        assertEquals(listOf(category, transfer), manage.observe().first().success())
        assertEquals(Unit, manage.delete(category).success())
        assertEquals(Result.Failure(AppError.STORAGE), manage.delete(transfer))
    }

    private fun category(id: Long, count: Int, last: Long = ledger.clock, score: Double = 0.0) =
        CategoryAccountHabit(2, id, count, last, score, last)
    private fun transfer(from: Long, to: Long, count: Int) = TransferHabit(from, to, count, ledger.clock, 0.0, ledger.clock)
}
