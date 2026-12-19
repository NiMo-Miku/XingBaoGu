package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.statistics.AssetStat
import com.xingbaogu.core.model.statistics.CategoryStat
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.statistics.GetStatisticsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 统计页档位：日常 / 月统计 / 年统计 / 自定义。 */
enum class StatisticsPeriod { DAILY, MONTH, YEAR, CUSTOM }

/** 日常档的两个时间口径：近7天 / 本周。 */
enum class DailyWindow { LAST7, THIS_WEEK }

/** 圆环旁的维度三态：全部 → 收入 → 支出 循环。 */
enum class StatisticsDimensionMode { ALL, INCOME, EXPENSE }

/** 二级分类弹窗：该时段该二级分类的全部账单。 */
data class BillDialogState(
    val childId: Long?,
    val childName: String,
    val parentOnly: Boolean = false,
    val items: List<LedgerItem> = emptyList(),
    val loading: Boolean = true,
)

/** 统计页：档位筛选 + 汇总 + 圆环（全部态双环）+ 分类排行（可下钻二级 → 账单弹窗）。 */
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val getStatistics: GetStatisticsUseCase,
    private val getBills: GetBillsUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val period: StatisticsPeriod = StatisticsPeriod.MONTH,
        val dailyWindow: DailyWindow = DailyWindow.LAST7,
        val month: String = YearMonth.now().toString(),
        val year: Int = Year.now().value,
        val customStart: LocalDate? = null,
        val customEnd: LocalDate? = null,
        val dimensionMode: StatisticsDimensionMode = StatisticsDimensionMode.ALL,
        val expense: StatisticsData? = null,
        val income: StatisticsData? = null,
        val assetStats: List<AssetStat> = emptyList(),
        val loading: Boolean = true,
        val error: AppError? = null,
        val drillParentId: Long? = null,
        val drillParentName: String? = null,
        val drillCategories: List<CategoryStat> = emptyList(),
        val billDialog: BillDialogState? = null,
    )

    private val zone = ZoneId.systemDefault()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var job: Job? = null
    private var drillJob: Job? = null
    private var dialogJob: Job? = null

    fun bind(bookId: Long) {
        val current = _state.value
        if (bookId == current.bookId) return
        job?.cancel()
        drillJob?.cancel()
        dialogJob?.cancel()
        _state.value = current.copy(
            bookId = bookId, expense = null, income = null, assetStats = emptyList(),
            loading = bookId > 0, error = null, drillParentId = null, drillParentName = null,
            drillCategories = emptyList(), billDialog = null,
        )
        load()
    }

    fun setPeriod(period: StatisticsPeriod) {
        if (period == _state.value.period) return
        _state.value = cleared(_state.value.copy(period = period))
        load()
    }

    fun setDailyWindow(window: DailyWindow) {
        if (window == _state.value.dailyWindow) return
        _state.value = cleared(_state.value.copy(dailyWindow = window))
        load()
    }

    fun selectMonth(month: String) {
        if (month == _state.value.month) return
        _state.value = cleared(_state.value.copy(month = month))
        load()
    }

    fun selectYear(year: Int) {
        if (year == _state.value.year) return
        _state.value = cleared(_state.value.copy(year = year))
        load()
    }

    fun setCustomRange(start: LocalDate, end: LocalDate) {
        val lo = if (start <= end) start else end
        val hi = if (start <= end) end else start
        _state.value = cleared(_state.value.copy(period = StatisticsPeriod.CUSTOM, customStart = lo, customEnd = hi))
        load()
    }

    /** 圆环旁三态循环：全部 → 收入 → 支出 → 全部。 */
    fun cycleDimension() {
        val next = when (_state.value.dimensionMode) {
            StatisticsDimensionMode.ALL -> StatisticsDimensionMode.INCOME
            StatisticsDimensionMode.INCOME -> StatisticsDimensionMode.EXPENSE
            StatisticsDimensionMode.EXPENSE -> StatisticsDimensionMode.ALL
        }
        _state.value = cleared(_state.value.copy(dimensionMode = next))
    }

    fun setDimensionMode(mode: StatisticsDimensionMode) {
        if (mode == _state.value.dimensionMode) return
        _state.value = cleared(_state.value.copy(dimensionMode = mode))
    }

    /** 点一级分类（圆环扇区或排行）→ 排行改为该一级分类下的二级分类。 */
    fun drillTo(parentId: Long, parentName: String) {
        val dim = worldDimension() ?: return
        if (parentId <= 0) return
        _state.value = _state.value.copy(
            drillParentId = parentId, drillParentName = parentName, drillCategories = emptyList(),
            billDialog = null,
        )
        loadDrill(dim, parentId)
    }

    /** 「全部」态排行里的收入/支出分类也可以直接下钻（同时把维度切到该方向）。 */
    fun drillToDimension(dimension: StatisticsDimension, parentId: Long, parentName: String) {
        if (dimension == StatisticsDimension.ASSET) return
        val mode = if (dimension == StatisticsDimension.INCOME) StatisticsDimensionMode.INCOME
        else StatisticsDimensionMode.EXPENSE
        _state.value = _state.value.copy(dimensionMode = mode)
        drillTo(parentId, parentName)
    }

    fun backToRanking() {
        drillJob?.cancel()
        _state.value = _state.value.copy(
            drillParentId = null, drillParentName = null, drillCategories = emptyList(), billDialog = null,
        )
    }

    /** 点二级分类 → 弹窗显示该时段该二级分类的全部账单。 */
    fun openBillDialog(childId: Long, childName: String) {
        openBillDialog(childId, childName, parentOnly = false)
    }

    fun openParentOnlyBillDialog(parentId: Long, parentName: String) {
        openBillDialog(parentId, parentName, parentOnly = true)
    }

    private fun openBillDialog(categoryId: Long, categoryName: String, parentOnly: Boolean) {
        val dim = worldDimension() ?: return
        val range = rangeFor(_state.value) ?: return
        if (categoryId <= 0) return
        _state.value = _state.value.copy(billDialog = BillDialogState(
            childId = categoryId.takeUnless { parentOnly }, childName = categoryName, parentOnly = parentOnly,
        ))
        dialogJob?.cancel()
        dialogJob = viewModelScope.launch {
            val items = mutableListOf<LedgerItem>()
            var cursor: LedgerCursor? = null
            var failure: AppError? = null
            do {
                val query = BillQuery(
                    bookId = _state.value.bookId,
                    range = range,
                    parentCategoryId = if (parentOnly) categoryId else _state.value.drillParentId,
                    childCategoryId = categoryId.takeUnless { parentOnly },
                    parentOnlyCategory = parentOnly,
                    type = if (dim == StatisticsDimension.EXPENSE) LedgerDisplayType.EXPENSE else LedgerDisplayType.INCOME,
                    pageSize = 200,
                )
                when (val r = getBills(query, cursor)) {
                    is Result.Success -> {
                        items += r.value.items
                        cursor = r.value.nextCursor
                    }
                    is Result.Failure -> {
                        failure = r.error
                        cursor = null
                    }
                }
            } while (cursor != null)
            _state.value = _state.value.copy(
                billDialog = BillDialogState(
                    childId = categoryId.takeUnless { parentOnly }, childName = categoryName,
                    parentOnly = parentOnly, items = items, loading = false,
                ),
            )
            if (failure != null) _state.value = _state.value.copy(error = failure)
        }
    }

    fun dismissBillDialog() {
        dialogJob?.cancel()
        _state.value = _state.value.copy(billDialog = null)
    }

    private fun worldDimension(): StatisticsDimension? = when (_state.value.dimensionMode) {
        StatisticsDimensionMode.INCOME -> StatisticsDimension.INCOME
        StatisticsDimensionMode.EXPENSE -> StatisticsDimension.EXPENSE
        StatisticsDimensionMode.ALL -> null
    }

    private fun cleared(s: UiState): UiState {
        drillJob?.cancel()
        dialogJob?.cancel()
        return s.copy(
            drillParentId = null, drillParentName = null, drillCategories = emptyList(), billDialog = null,
        )
    }

    private fun loadDrill(dim: StatisticsDimension, parentId: Long) {
        val range = rangeFor(_state.value) ?: return
        val bookId = _state.value.bookId
        drillJob?.cancel()
        drillJob = viewModelScope.launch {
                val query = StatisticsQuery(
                bookId = bookId, zoneId = zone.id, range = range, dimension = dim,
                parentCategoryId = parentId,
            )
            getStatistics(query).catch { emit(Result.Failure(AppError.STORAGE)) }.first().let { r ->
                when (r) {
                    is Result.Success -> _state.value = _state.value.copy(drillCategories = r.value.categories)
                    is Result.Failure -> _state.value = _state.value.copy(error = r.error)
                }
            }
        }
    }

    private fun startOf(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun rangeFor(s: UiState): TimeRange? = when (s.period) {
        StatisticsPeriod.DAILY -> {
            val today = LocalDate.now(zone)
            if (s.dailyWindow == DailyWindow.THIS_WEEK) {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                TimeRange(startOf(monday), startOf(monday.plusDays(7)))
            } else {
                TimeRange(startOf(today.minusDays(6)), startOf(today.plusDays(1)))
            }
        }
        StatisticsPeriod.MONTH -> {
            val ym = YearMonth.parse(s.month)
            TimeRange(startOf(ym.atDay(1)), startOf(ym.plusMonths(1).atDay(1)))
        }
        StatisticsPeriod.YEAR -> TimeRange(
            startOf(LocalDate.of(s.year, 1, 1)), startOf(LocalDate.of(s.year + 1, 1, 1)),
        )
        StatisticsPeriod.CUSTOM -> {
            val a = s.customStart
            val b = s.customEnd
            if (a == null || b == null) null
            else TimeRange(startOf(a), startOf(b.plusDays(1)))
        }
    }

    fun load() {
        val s = _state.value
        if (s.bookId <= 0) return
        job?.cancel()
        val range = rangeFor(s)
        if (range == null) {
            _state.value = s.copy(expense = null, income = null, assetStats = emptyList(), loading = false, error = null)
            return
        }
        job = viewModelScope.launch {
            _state.value = _state.value.copy(loading = _state.value.expense == null, error = null)
            val results = coroutineScope {
                val exp = async { getStatistics(StatisticsQuery(s.bookId, zone.id, range, StatisticsDimension.EXPENSE)).first() }
                val inc = async { getStatistics(StatisticsQuery(s.bookId, zone.id, range, StatisticsDimension.INCOME)).first() }
                val asset = async { getStatistics(StatisticsQuery(s.bookId, zone.id, range, StatisticsDimension.ASSET)).first() }
                Triple(exp.await(), inc.await(), asset.await())
            }
            val (e, i, a) = results
            val failure = when {
                e is Result.Failure -> e.error
                i is Result.Failure -> i.error
                a is Result.Failure -> a.error
                else -> null
            }
            if (failure != null) {
                _state.value = _state.value.copy(loading = false, error = failure)
            } else if (e is Result.Success && i is Result.Success && a is Result.Success) {
                _state.value = _state.value.copy(
                    expense = e.value,
                    income = i.value,
                    assetStats = a.value.assets,
                    loading = false, error = null,
                )
                val dim = worldDimension()
                val parentId = _state.value.drillParentId
                if (dim != null && parentId != null) loadDrill(dim, parentId)
            }
        }
    }
}
