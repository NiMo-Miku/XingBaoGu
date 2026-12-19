package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.domain.repository.CycleRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.bill.applyBalance
import com.xingbaogu.domain.usecase.bill.validateReferences
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

public class RunDueCyclesUseCase(
    private val cycles: CycleRepository,
    private val ledger: LedgerWriteRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public data class Reminder(public val cycle: Cycle, public val scheduledAt: Long)

    public data class Report(public val billIds: List<Long>, public val reminders: List<Reminder>)

    /** Returns reminders for the caller to deliver after the ledger transaction commits. */
    public suspend operator fun invoke(throughTime: Long = now()): Result<Report> = dispatchers.ledgerCall {
        val due = cycles.listDue(throughTime).requireValue()
        val updatedAt = now()
        ledger.inTransaction {
            val billIds = mutableListOf<Long>()
            val reminders = mutableListOf<Reminder>()
            for (listed in due) {
                val cycle = findCycle(listed.id) ?: continue
                if (!cycle.enabled || cycle.nextTime > throughTime) continue

                val rule = CycleRule.parse(cycle.rule)
                var scheduledAt = cycle.nextTime
                while (scheduledAt <= throughTime) {
                    currentCoroutineContext().ensureActive()
                    val nextTime = rule.nextAfter(scheduledAt, zone)
                    if (cycle.autoCreate) {
                        val bill = cycle.toBill(scheduledAt, updatedAt)
                        validateReferences(bill)
                        billIds += insertBill(bill)
                        applyBalance(bill, updatedAt)
                    } else {
                        reminders += Reminder(cycle, scheduledAt)
                    }
                    scheduledAt = nextTime
                }
                updateCycle(cycle.copy(nextTime = scheduledAt, updateTime = updatedAt))
            }
            Report(billIds.toList(), reminders.toList())
        }
    }

    private fun Cycle.toBill(scheduledAt: Long, updatedAt: Long): Bill {
        require(amount > 0)
        return Bill(
            bookId = bookId, type = type, amount = amount, assetId = assetId,
            parentCategoryId = parentCategoryId, childCategoryId = childCategoryId, remark = remark,
            time = scheduledAt, createTime = updatedAt, updateTime = updatedAt,
        )
    }
}

/** The supported RRULE fields are FREQ, INTERVAL, and a single monthly BYMONTHDAY. */
private class CycleRule private constructor(
    private val frequency: Frequency,
    private val interval: Long,
    private val monthDay: Int?,
) {
    private enum class Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }

    fun nextAfter(time: Long, zone: ZoneId): Long {
        val current = Instant.ofEpochMilli(time).atZone(zone)
        val date = current.toLocalDate()
        val nextDate = when (frequency) {
            Frequency.DAILY -> date.plusDays(interval)
            Frequency.WEEKLY -> date.plusWeeks(interval)
            Frequency.MONTHLY -> nextMonthDay(date, interval, monthDay ?: date.dayOfMonth)
            Frequency.YEARLY -> nextMonthDay(date, interval * 12, date.dayOfMonth)
        }
        return nextDate.atTime(current.toLocalTime()).atZone(zone).toInstant().toEpochMilli().also {
            require(it > time) { "Cycle rule must advance time" }
        }
    }

    private fun nextMonthDay(date: LocalDate, step: Long, day: Int): LocalDate {
        var month = YearMonth.from(date)
        // Invalid calendar dates are skipped. Gregorian month lengths repeat every 400 years.
        repeat(4_800) {
            month = month.plusMonths(step)
            if (day <= month.lengthOfMonth()) return month.atDay(day)
        }
        throw IllegalArgumentException("Cycle rule has no matching date")
    }

    companion object {
        fun parse(rule: String): CycleRule {
            val fields = mutableMapOf<String, String>()
            for (part in rule.trim().uppercase(Locale.ROOT).removePrefix("RRULE:").split(';')) {
                val pair = part.split('=', limit = 2).map(String::trim)
                require(pair.size == 2 && pair[0] in setOf("FREQ", "INTERVAL", "BYMONTHDAY"))
                require(fields.put(pair[0], pair[1]) == null) { "Duplicate cycle rule field" }
            }
            val frequency = Frequency.valueOf(fields["FREQ"].orEmpty())
            val interval = fields["INTERVAL"]?.toInt() ?: 1
            require(interval > 0)
            val monthDay = fields["BYMONTHDAY"]?.toInt()
            require(monthDay == null || (frequency == Frequency.MONTHLY && monthDay in 1..31))
            return CycleRule(frequency, interval.toLong(), monthDay)
        }
    }
}
