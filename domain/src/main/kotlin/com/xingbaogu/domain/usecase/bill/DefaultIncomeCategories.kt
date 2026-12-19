package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.CategoryType

/** 兼容已有账本：内置收入一级分类用同名隐藏子类保存，不开放普通隐藏分类。 */
public object DefaultIncomeCategories {
    public val names: List<String> = listOf(
        "工资", "奖金", "兼职外快", "理财盈利", "礼金人情", "借入",
        "礼物", "生活费", "中奖", "二手闲置", "补贴", "其他",
    )

    public fun isCarrier(parent: ParentCategory, child: ChildCategory): Boolean =
        !parent.hide && parent.type == CategoryType.INCOME && parent.name in names &&
            child.hide && child.parentId == parent.id && child.type == parent.type && child.name == parent.name
}
