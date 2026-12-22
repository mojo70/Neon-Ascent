package com.neon.ascent.core.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_79_80 = object : Migration(79, 80) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `glucose_subjects` (
                `id` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `displayName` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `glucose_readings_new` (
                `timestamp` INTEGER NOT NULL,
                `value` INTEGER NOT NULL,
                `trend` TEXT NOT NULL,
                `rawDt` TEXT,
                `subjectId` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                PRIMARY KEY(`subjectId`, `timestamp`)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            INSERT OR REPLACE INTO `glucose_readings_new` (`timestamp`, `value`, `trend`, `rawDt`, `subjectId`, `source`)
            SELECT `timestamp`, `value`, `trend`, `rawDt`, 'self', 'SHARE'
            FROM `glucose_readings`
            """.trimIndent()
        )

        db.execSQL("DROP TABLE `glucose_readings`")
        db.execSQL("ALTER TABLE `glucose_readings_new` RENAME TO `glucose_readings`")

        db.execSQL(
            """
            INSERT OR IGNORE INTO `glucose_subjects` (`id`, `type`, `displayName`, `createdAt`)
            SELECT 'self', 'SELF', 'You', strftime('%s','now') * 1000
            WHERE EXISTS (SELECT 1 FROM `glucose_readings` WHERE `subjectId` = 'self')
            """.trimIndent()
        )
    }
}
