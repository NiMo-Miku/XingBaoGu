package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.prediction.GoalForecastStatus
import com.xingbaogu.core.model.statistics.DailyTotals
import com.xingbaogu.core.model.statistics.TrendPoint
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PredictionTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun `goal uses the last 30 days of net savings and rounds completion upwards`() {
        val history = List(30) { daysAgo ->
            DailyTotals(today.minusDays(daysAgo.toLong()).toString(), expense = 15.0, income = 100.0)
        } + listOf(DailyTotals("2026-11-08", income = 8000.0), DailyTotals("2026-12-09", income = 8000.0))
        val forecast = GoalPredictor.forecast(50_000.0, 23_400.0, history, today, today.plusDays(312))

        assertEquals(GoalForecastStatus.PROJECTED, forecast.status)
        assertEquals(85.0, forecast.dailyRate)
        assertEquals(313, forecast.daysNeeded)
        assertEquals(today.plusDays(313).toString(), forecast.expectedDate)
        assertFalse(forecast.onTrack)
        assertTrue(GoalPredictor.forecast(50_000.0, 23_400.0, history, today, today.plusDays(313)).onTrack)
    }

    @Test
    fun `reached goal is complete and a nonpositive saving rate has no date`() {
        val reached = GoalPredictor.forecast(25.0, 25.0, emptyList(), today)
        assertEquals(GoalForecastStatus.REACHED, reached.status)
        assertEquals(today.toString(), reached.expectedDate)
        assertEquals(0, reached.daysNeeded)

        val history = listOf(DailyTotals(today.toString(), expense = 10.0, income = 5.0))
        for (days in listOf(emptyList(), history)) {
            val unavailable = GoalPredictor.forecast(25.0, 0.0, days, today)
            assertEquals(GoalForecastStatus.UNAVAILABLE, unavailable.status)
            assertNull(unavailable.expectedDate)
            assertNull(unavailable.daysNeeded)
            assertFalse(unavailable.onTrack)
        }
    }

    @Test
    fun `spending weights favor recent months and a large outlier is replaced by older history`() {
        val history = listOf(month(3, 100.0), month(2, 200.0), month(1, 100.0), month(4, 500.0))
        assertEquals(130.0, SpendingForecaster.predictNextMonth(history), 1e-9)
        assertEquals(87.5, SpendingForecaster.predictNextMonth(listOf(month(1, 150.0), month(2, 50.0))), 1e-9)
        assertEquals(0.0, SpendingForecaster.predictNextMonth(emptyList()))
    }

    @Test
    fun `fund projections use simple interest and seven recent daily yields`() {
        assertEquals(7.5, FundIncomeForecaster.forecast(10_000.0, 0.25, 30), 1e-9)
        val annualRate = FundIncomeForecaster.calculateSevenDayAnnualRate(List(7) { 0.25 } + 5.0)
        assertEquals(0.009125, annualRate, 1e-9)
        assertEquals(7.5, FundIncomeForecaster.forecastByAnnualRate(10_000.0, annualRate, 30), 1e-9)
        assertEquals(0.0, FundIncomeForecaster.calculateSevenDayAnnualRate(List(6) { 0.25 }))
        assertThrows<IllegalArgumentException> { FundIncomeForecaster.forecast(10_000.0, 5.01, 30) }
        assertThrows<IllegalArgumentException> { FundIncomeForecaster.forecastByAnnualRate(10_000.0, annualRate, -1) }
    }

    private fun month(month: Int, expense: Double) = TrendPoint(LocalDate.of(2026, month, 1).toString(), expense, 0.0)
}
