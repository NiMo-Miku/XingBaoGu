package com.xingbaogu.income

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 平台自动同步完成后的轻量刷新信号；不存储业务数据。 */
@Singleton
class FundIncomeSyncEvents @Inject constructor() {
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()
    internal fun notifyChanged() { changes.update { it + 1 } }
}
