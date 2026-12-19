package com.xingbaogu.ui.uimaterial3

import android.content.Context

/**
 * UI 显示偏好（占位版用 SharedPreferences 简单持久化）。
 * 控制首页账单行的字段显隐：账本 / 账户 / 备注、是否仅显示子分类。
 */
object DisplayPrefs {
    private const val NAME = "ui_display_prefs"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var showBook = true
    var showAccount = true
    var showRemark = true
    var onlyChildCategory = false
    var swapRemarkCategory = false
    private var ctx: Context? = null

    fun init(context: Context) {
        ctx = context.applicationContext
        val p = sp(ctx!!)
        showBook = p.getBoolean("showBook", true)
        showAccount = p.getBoolean("showAccount", true)
        showRemark = p.getBoolean("showRemark", true)
        onlyChildCategory = p.getBoolean("onlyChildCategory", false)
        swapRemarkCategory = p.getBoolean("swapRemarkCategory", false)
    }

    fun updateShowBook(v: Boolean) { showBook = v; persist("showBook", v) }
    fun updateShowAccount(v: Boolean) { showAccount = v; persist("showAccount", v) }
    fun updateShowRemark(v: Boolean) { showRemark = v; persist("showRemark", v) }
    fun updateOnlyChildCategory(v: Boolean) { onlyChildCategory = v; persist("onlyChildCategory", v) }
    fun updateSwapRemarkCategory(v: Boolean) { swapRemarkCategory = v; persist("swapRemarkCategory", v) }

    private fun persist(key: String, v: Boolean) {
        ctx?.let { sp(it).edit().putBoolean(key, v).apply() }
    }
}
