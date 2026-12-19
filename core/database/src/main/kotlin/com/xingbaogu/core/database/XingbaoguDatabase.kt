package com.xingbaogu.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.xingbaogu.core.database.dao.AssetDao
import com.xingbaogu.core.database.dao.AssetHistoryDao
import com.xingbaogu.core.database.dao.AssetIncomeDao
import com.xingbaogu.core.database.dao.AssetInterestDao
import com.xingbaogu.core.database.dao.BillDao
import com.xingbaogu.core.database.dao.BookDao
import com.xingbaogu.core.database.dao.BudgetDao
import com.xingbaogu.core.database.dao.CategoryDao
import com.xingbaogu.core.database.dao.ConfigDao
import com.xingbaogu.core.database.dao.CycleDao
import com.xingbaogu.core.database.dao.DebtDao
import com.xingbaogu.core.database.dao.HabitDao
import com.xingbaogu.core.database.dao.StatisticsDao
import com.xingbaogu.core.database.dao.StatisticsSettingDao
import com.xingbaogu.core.database.dao.SubscriptionDao
import com.xingbaogu.core.database.dao.TagDao
import com.xingbaogu.core.database.dao.ThemeDao
import com.xingbaogu.core.database.dao.TransferDao
import com.xingbaogu.core.database.entity.AccountBookEntity
import com.xingbaogu.core.database.entity.AssetEntity
import com.xingbaogu.core.database.entity.AssetHistoryEntity
import com.xingbaogu.core.database.entity.AssetIncomeEntity
import com.xingbaogu.core.database.entity.AssetInterestEntity
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.entity.BudgetEntity
import com.xingbaogu.core.database.entity.CategoryAccountHabitEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ConfigEntity
import com.xingbaogu.core.database.entity.CycleEntity
import com.xingbaogu.core.database.entity.DebtEntity
import com.xingbaogu.core.database.entity.DebtRepaymentEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity
import com.xingbaogu.core.database.entity.StatisticsSettingEntity
import com.xingbaogu.core.database.entity.SubscriptionEntity
import com.xingbaogu.core.database.entity.TagEntity
import com.xingbaogu.core.database.entity.ThemeEntity
import com.xingbaogu.core.database.entity.TransferEntity
import com.xingbaogu.core.database.entity.TransferHabitEntity
import com.xingbaogu.core.database.migration.Migrations

@Database(
    entities = [
        AccountBookEntity::class,
        AssetEntity::class,
        AssetHistoryEntity::class,
        AssetIncomeEntity::class,
        AssetInterestEntity::class,
        BillEntity::class,
        BudgetEntity::class,
        CategoryAccountHabitEntity::class,
        ChildCategoryEntity::class,
        ConfigEntity::class,
        CycleEntity::class,
        DebtEntity::class,
        DebtRepaymentEntity::class,
        ParentCategoryEntity::class,
        StatisticsSettingEntity::class,
        SubscriptionEntity::class,
        TagEntity::class,
        ThemeEntity::class,
        TransferEntity::class,
        TransferHabitEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
internal abstract class XingbaoguDatabase : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun assetHistoryDao(): AssetHistoryDao
    abstract fun assetIncomeDao(): AssetIncomeDao
    abstract fun assetInterestDao(): AssetInterestDao
    abstract fun billDao(): BillDao
    abstract fun bookDao(): BookDao
    abstract fun budgetDao(): BudgetDao
    abstract fun categoryDao(): CategoryDao
    abstract fun configDao(): ConfigDao
    abstract fun cycleDao(): CycleDao
    abstract fun debtDao(): DebtDao
    abstract fun habitDao(): HabitDao
    abstract fun statisticsDao(): StatisticsDao
    abstract fun statisticsSettingDao(): StatisticsSettingDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun tagDao(): TagDao
    abstract fun themeDao(): ThemeDao
    abstract fun transferDao(): TransferDao

    companion object {
        fun open(context: Context, name: String = "xingbaogu.db"): XingbaoguDatabase =
            Room.databaseBuilder(context.applicationContext, XingbaoguDatabase::class.java, name)
                .addMigrations(*Migrations.all())
                .build()
    }
}
