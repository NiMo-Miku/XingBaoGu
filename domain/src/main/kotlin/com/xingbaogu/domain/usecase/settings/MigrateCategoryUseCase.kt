package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

/**
 * 把一个分类名下的记录批量迁移到另一个分类：账单、周期账单、订阅、预算与记账习惯在同一个事务里改挂。
 * 来源与目标必须同类型（支出/收入），目标不能是隐藏分类；来源是父类且未指定 [fromChildId] 时，
 * 连同它全部子类名下的记录一起迁移。分类本身不删除，迁移后来源若无其他引用即可删除。
 */
public class MigrateCategoryUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public suspend operator fun invoke(
        fromParentId: Long,
        fromChildId: Long?,
        toParentId: Long,
        toChildId: Long?,
    ): Result<Unit> = dispatchers.ledgerCall {
        require(fromParentId > 0 && toParentId > 0)
        ledger.inTransaction {
            val from = findParentCategory(fromParentId) ?: ledgerConflict()
            val to = findParentCategory(toParentId) ?: ledgerConflict()
            require(from.type == to.type) { "只能迁移到同类型的分类" }
            require(!to.hide) { "目标分类已隐藏" }
            val fromChild = fromChildId?.let { findChildCategory(it) ?: ledgerConflict() }
            val toChild = toChildId?.let { findChildCategory(it) ?: ledgerConflict() }
            require(fromChild == null || fromChild.parentId == from.id) { "来源子类不属于该分类" }
            require(toChild == null || toChild.parentId == to.id) { "目标子类不属于该分类" }
            require(toChild?.hide != true) { "目标子类已隐藏" }
            require(to.id != from.id || toChild?.id != fromChild?.id) { "目标与来源相同" }
            recategorize(from.id, fromChild?.id, to.id, toChild?.id)
        }
    }
}
