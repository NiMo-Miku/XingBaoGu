package com.xingbaogu.core.database.seed

import android.content.Context
import com.xingbaogu.core.database.XingbaoguDatabase

@Suppress("UNUSED_PARAMETER")
internal suspend fun seedForBuild(context: Context, db: XingbaoguDatabase, now: Long) {
    DefaultDataSeeder(db).seed(now)
}
