package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.Quote

/** The use case must check the network and market switches before remote access. */
public interface MarketRepository {
    /** Uses the source's ISO yield dates unchanged. Both supplied date bounds are inclusive. */
    public suspend fun getFundYields(code: String, from: String?, to: String): Result<List<FundYield>>
    public suspend fun getFundInfo(code: String): Result<FundInfo>
    public suspend fun searchFunds(query: String): Result<List<FundInfo>> = Result.Success(emptyList())

    /** A cached fallback carries its original timestamp and is marked stale. */
    public suspend fun getQuote(symbol: String): Result<Quote>
    public suspend fun getCachedQuote(symbol: String): Result<Quote?>
}
