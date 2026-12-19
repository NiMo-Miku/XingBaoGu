package com.xingbaogu.domain.usecase.statistics

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.domain.repository.StatisticsRepository
import java.time.YearMonth
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.Flow

public class GetCalendarMonthUseCase public constructor(
    private val repository: StatisticsRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public operator fun invoke(bookId: Long, month: String, zoneId: String): Flow<Result<CalendarMonth>> =
        observeOnIo(dispatchers) {
            require(bookId > 0)
            requireValidMonth(month)
            requireValidZone(zoneId)
            repository.observeCalendarMonth(bookId, month, zoneId)
        }
}

internal fun requireValidMonth(month: String) {
    val parsed = try {
        YearMonth.parse(month)
    } catch (failure: DateTimeParseException) {
        throw IllegalArgumentException("Invalid ISO year-month", failure)
    }
    require(parsed.toString() == month) { "Expected a canonical ISO year-month" }
}
