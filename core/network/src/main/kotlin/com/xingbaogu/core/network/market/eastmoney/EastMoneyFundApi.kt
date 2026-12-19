package com.xingbaogu.core.network.market.eastmoney

import com.xingbaogu.core.network.market.MarketException
import com.xingbaogu.core.network.market.MarketHttp
import com.xingbaogu.core.network.market.decodeMarket
import com.xingbaogu.core.network.market.marketJson
import com.xingbaogu.core.network.market.model.FundInfoDto
import com.xingbaogu.core.network.market.model.FundValueKind
import com.xingbaogu.core.network.market.model.FundYieldDto
import com.xingbaogu.core.network.market.model.MarketSource
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class EastMoneyFundApi(
    private val marketHttp: MarketHttp,
    private val historyEndpoint: HttpUrl = "https://api.fund.eastmoney.com/f10/lsjz".toHttpUrl(),
    private val infoEndpoint: HttpUrl = "https://fundmobapi.eastmoney.com/FundMNewApi/FundMNFInfo".toHttpUrl(),
    private val searchEndpoint: HttpUrl = "https://fundsuggest.eastmoney.com/FundSearch/api/FundSearchAPI.ashx".toHttpUrl(),
) {
    suspend fun searchFunds(query: String): List<FundInfoDto> {
        val term = query.trim()
        require(term.isNotEmpty() && term.length <= 80)
        val url = searchEndpoint.newBuilder().addQueryParameter("m", "1").addQueryParameter("key", term).build()
        val bytes = marketHttp.get(url, REFERER)
        return decodeMarket(SOURCE) {
            val root = readEnvelope(bytes)
            val rows = requireNotNull(root["Datas"]).jsonArray
            rows.take(30).mapNotNull { element ->
                val row = element.jsonObject
                val info = row["FundBaseInfo"]?.takeUnless { it == JsonNull }?.jsonObject ?: return@mapNotNull null
                val code = info.text("FCODE") ?: return@mapNotNull null
                val name = info.text("SHORTNAME") ?: return@mapNotNull null
                if (!FUND_CODE.matches(code)) return@mapNotNull null
                // Search may include stock hits and funds with unknown types; never imply they accrue money-market yields.
                val kind = runCatching { info.fundValueKind(name) }.getOrNull() ?: return@mapNotNull null
                if (kind != FundValueKind.TEN_THOUSAND_YIELD) return@mapNotNull null
                FundInfoDto(code, name, kind, null, null)
            }.distinctBy { it.code }
        }
    }

    /** Both bounds are inclusive. A first sync defaults to the seven days ending at [to]. */
    suspend fun getFundYields(code: String, from: LocalDate?, to: LocalDate): List<FundYieldDto> {
        val start = from ?: to.minus(6, DateTimeUnit.DAY)
        if (start > to) return emptyList()
        if (fetchFund(code) { _, _, kind -> kind } != FundValueKind.TEN_THOUSAND_YIELD) {
            throw MarketException.UnsupportedFundType()
        }

        val observations = mutableListOf<FundYieldDto>()
        var rowsRead = 0
        for (pageIndex in 1..MAX_HISTORY_PAGES) {
            val url = historyEndpoint.newBuilder()
                .addQueryParameter("fundCode", code)
                .addQueryParameter("pageIndex", pageIndex.toString())
                .addQueryParameter("pageSize", PAGE_SIZE.toString())
                .addQueryParameter("startDate", start.toString())
                .addQueryParameter("endDate", to.toString())
                .build()
            val page = parseHistoryPage(marketHttp.get(url, REFERER), start, to)
            observations += page.observations
            rowsRead += page.rowCount
            if (page.totalCount != null) {
                if (rowsRead >= page.totalCount) return observations
                if (page.rowCount == 0) throw MarketException.InvalidResponse(SOURCE)
            } else if (page.rowCount < PAGE_SIZE) {
                return observations
            }
        }
        throw MarketException.InvalidResponse(SOURCE)
    }

    suspend fun getFundInfo(code: String): FundInfoDto = fetchFund(code) { row, name, kind ->
        val value = when (kind) {
            FundValueKind.TEN_THOUSAND_YIELD -> (row.text("DWJZ") ?: row.text("NAV"))?.toYield()
            FundValueKind.NAV -> row.text("NAV")?.toDouble()?.also { require(it.isFinite() && it >= 0.0) }
        }
        val date = row.text("PDATE")?.let { LocalDate.parse(it) }
        FundInfoDto(code, name, kind, date, value)
    }

    private suspend fun <T> fetchFund(code: String, read: (JsonObject, String, FundValueKind) -> T): T {
        require(FUND_CODE.matches(code)) { "A fund code must consist of six digits" }
        val url = infoEndpoint.newBuilder()
            .addQueryParameter("pageIndex", "1")
            .addQueryParameter("pageSize", "1")
            .addQueryParameter("plat", "Android")
            .addQueryParameter("appType", "ttjj")
            .addQueryParameter("product", "EFund")
            .addQueryParameter("Version", "1")
            .addQueryParameter("deviceid", "1")
            .addQueryParameter("Fcodes", code)
            .build()
        val bytes = marketHttp.get(url, REFERER)
        return decodeMarket(SOURCE) {
            val root = readEnvelope(bytes)
            val rows = requireNotNull(root["Datas"]).jsonArray
            val row = requireNotNull(rows.map { it.jsonObject }.singleOrNull { it.text("FCODE") == code })
            val name = requireNotNull(row.text("SHORTNAME"))
            read(row, name, row.fundValueKind(name))
        }
    }

    private suspend fun parseHistoryPage(bytes: ByteArray, from: LocalDate, to: LocalDate): HistoryPage =
        decodeMarket(SOURCE) {
            val root = readEnvelope(bytes)
            val rootTotal = root.text("TotalCount")?.toInt()
            val payload = requireNotNull(root["Data"])
            if (payload == JsonNull && rootTotal == 0) return@decodeMarket HistoryPage(emptyList(), 0, 0)
            val data = payload.jsonObject
            val total = rootTotal ?: data.text("TotalCount")?.toInt()
            require(total == null || total >= 0)
            val history = requireNotNull(data["LSJZList"])
            val rows = if (history == JsonNull && total == 0) emptyList() else history.jsonArray
            val observations = rows.mapNotNull {
                val row = it.jsonObject
                val date = LocalDate.parse(requireNotNull(row.text("FSRQ")))
                if (date in from..to) row.text("DWJZ")?.let { value -> FundYieldDto(date, value.toYield()) } else null
            }
            HistoryPage(observations, rows.size, total)
        }

    private data class HistoryPage(val observations: List<FundYieldDto>, val rowCount: Int, val totalCount: Int?)
}

private fun readEnvelope(bytes: ByteArray): JsonObject {
    val json = bytes.decodeToString(throwOnInvalidSequence = true)
    val root = marketJson.parseToJsonElement(json).jsonObject
    for (key in listOf("ErrCode", "ErrorCode")) {
        val error = root[key]
        require(error == null || error == JsonNull || error.jsonPrimitive.content.toInt() == 0)
    }
    root["Success"]?.let { require(it.jsonPrimitive.booleanOrNull == true) }
    return root
}

private fun JsonObject.text(name: String): String? = this[name]?.takeUnless { it == JsonNull }
    ?.jsonPrimitive?.content?.trim()?.takeUnless { it.isEmpty() || it == "-" || it == "--" }

private fun String.toYield(): Double = toDouble().also { require(it in 0.0..5.0) }

private fun JsonObject.fundValueKind(name: String): FundValueKind {
    val types = FUND_TYPE_FIELDS.mapNotNull { text(it) }
    val knownKinds = types.mapNotNull { classifyType(it) }.distinct()
    return when {
        knownKinds.size == 1 -> knownKinds.single()
        types.isEmpty() -> when {
            MONEY_NAME.containsMatchIn(name) -> FundValueKind.TEN_THOUSAND_YIELD
            NAV_NAME.containsMatchIn(name) -> FundValueKind.NAV
            else -> throw MarketException.UnsupportedFundType()
        }
        else -> throw MarketException.UnsupportedFundType()
    }
}

private fun classifyType(type: String): FundValueKind? = when {
    MONEY_TYPE.matches(type) || type.equals("money market", ignoreCase = true) -> FundValueKind.TEN_THOUSAND_YIELD
    NAV_TYPE.matches(type) -> FundValueKind.NAV
    else -> null
}

private val FUND_TYPE_FIELDS = listOf("FTYPE", "FTYPENAME", "FUNDTYPE", "FUNDTYPENAME", "FundType", "FundTypeName", "TYPE")
private val FUND_CODE = Regex("[0-9]{6}")
private val MONEY_TYPE = Regex("货币(?:市场)?(?:型)?(?:基金)?(?:[-－—].+)?")
private val NAV_TYPE = Regex(
    "(?:(?:股票|混合|债券|指数|商品)(?:型)?(?:基金)?|QDII|FOF|REITs|ETF|LOF)(?:[-－—].+)?",
    RegexOption.IGNORE_CASE,
)
private val MONEY_NAME = Regex("货币(?:市场)?(?:型)?(?:基金|ETF)?[A-Za-z]?$")
private val NAV_NAME = Regex("(?:股票|混合|债券|指数|ETF(?:联接)?|QDII|FOF|LOF)(?:型)?(?:基金)?[A-Za-z]?$")
private const val REFERER = "https://fund.eastmoney.com/"
private const val PAGE_SIZE = 30
private const val MAX_HISTORY_PAGES = 500
private val SOURCE = MarketSource.EAST_MONEY
