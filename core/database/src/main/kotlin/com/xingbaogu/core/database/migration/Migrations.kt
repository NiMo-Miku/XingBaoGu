package com.xingbaogu.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal object Migrations {
    // Version 1 is created directly by Room. Register future upgrade paths here.

    /** v1 → v2：账单表新增报销相关列（可报销/已报销/报销金额/报销入账账户/报销时间）。 */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursable` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursed` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursementAmount` REAL")
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursementAssetId` INTEGER")
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursedAt` INTEGER")
        }
    }

    /** v2 → v3：账单表新增“报销收入账单 id”，用于删除原账单时级联删除报销账单。 */
    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `reimbursementBillId` INTEGER")
        }
    }

    /**
     * v3 → v4：账户类型并入新的五个一级类型（现金账户/资金账户/信贷账户/投资理财/充值账户），
     * 并新增简称、卡号两个可空字段。
     */
    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `asset` ADD COLUMN `shortName` TEXT")
            db.execSQL("ALTER TABLE `asset` ADD COLUMN `cardNumber` TEXT")
            db.execSQL(
                "UPDATE `asset` SET `type` = CASE `type` " +
                    "WHEN 1 THEN 1 WHEN 2 THEN 2 WHEN 3 THEN 3 WHEN 4 THEN 4 " +
                    "WHEN 5 THEN 2 WHEN 6 THEN 2 WHEN 7 THEN 3 ELSE `type` END",
            )
        }
    }

    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `paymentParts` TEXT NOT NULL DEFAULT '{}'")
        }
    }

    /** v5 → v6: allow a bill to target a parent category directly, preserving all rows and IDs. */
    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE `bill_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` INTEGER NOT NULL,
                `type` INTEGER NOT NULL, `amount` REAL NOT NULL, `assetId` INTEGER NOT NULL,
                `paymentParts` TEXT NOT NULL, `parentCategoryId` INTEGER NOT NULL, `childCategoryId` INTEGER,
                `time` INTEGER NOT NULL, `remark` TEXT, `tagIds` TEXT NOT NULL, `imagePath` TEXT,
                `currencyInfo` TEXT, `currencyAmount` REAL, `currencyRate` REAL,
                `excludeFromBudget` INTEGER NOT NULL, `excludeFromTotal` INTEGER NOT NULL,
                `reimbursable` INTEGER NOT NULL, `reimbursed` INTEGER NOT NULL, `reimbursementAmount` REAL,
                `reimbursementAssetId` INTEGER, `reimbursementBillId` INTEGER, `reimbursedAt` INTEGER,
                `poiAddress` TEXT, `createTime` INTEGER NOT NULL, `updateTime` INTEGER NOT NULL, `legacyBillId` INTEGER,
                FOREIGN KEY(`bookId`) REFERENCES `account_book`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`assetId`) REFERENCES `asset`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`childCategoryId`) REFERENCES `child_category`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )""".trimIndent())
            db.execSQL("""INSERT INTO `bill_new` SELECT `id`,`bookId`,`type`,`amount`,`assetId`,`paymentParts`,
                `parentCategoryId`,`childCategoryId`,`time`,`remark`,`tagIds`,`imagePath`,`currencyInfo`,
                `currencyAmount`,`currencyRate`,`excludeFromBudget`,`excludeFromTotal`,`reimbursable`,`reimbursed`,
                `reimbursementAmount`,`reimbursementAssetId`,`reimbursementBillId`,`reimbursedAt`,`poiAddress`,
                `createTime`,`updateTime`,`legacyBillId` FROM `bill`""".trimIndent())
            db.execSQL("DROP TABLE `bill`")
            db.execSQL("ALTER TABLE `bill_new` RENAME TO `bill`")
            db.execSQL("CREATE INDEX `index_bill_bookId_time` ON `bill` (`bookId`, `time`)")
            db.execSQL("CREATE INDEX `index_bill_assetId_time` ON `bill` (`assetId`, `time`)")
            db.execSQL("CREATE INDEX `index_bill_time` ON `bill` (`time`)")
            db.execSQL("CREATE INDEX `index_bill_type` ON `bill` (`type`)")
            db.execSQL("CREATE INDEX `index_bill_childCategoryId` ON `bill` (`childCategoryId`)")
        }
    }

    // 退款：支出记累计退款额，退款入账记原账单 id
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `refundAmount` REAL")
            db.execSQL("ALTER TABLE `bill` ADD COLUMN `refundSourceBillId` INTEGER")
            // 借贷记录与还款
            db.execSQL("CREATE TABLE IF NOT EXISTS `debt` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` INTEGER NOT NULL, `kind` INTEGER NOT NULL, `counterparty` TEXT NOT NULL, `amount` REAL NOT NULL, `time` INTEGER NOT NULL, `dueTime` INTEGER, `assetId` INTEGER NOT NULL, `repaid` REAL NOT NULL, `note` TEXT, `billId` INTEGER NOT NULL, `createTime` INTEGER NOT NULL, `updateTime` INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_bookId` ON `debt` (`bookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_billId` ON `debt` (`billId`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `debt_repayment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `debtId` INTEGER NOT NULL, `amount` REAL NOT NULL, `time` INTEGER NOT NULL, `assetId` INTEGER NOT NULL, `billId` INTEGER NOT NULL, `note` TEXT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_repayment_debtId` ON `debt_repayment` (`debtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_repayment_billId` ON `debt_repayment` (`billId`)")
        }
    }

    fun all(): Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
}
