package com.neon.ascent.core.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_78_79 = object : Migration(78, 79) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `glucose_readings` (
                `timestamp` INTEGER NOT NULL,
                `value` INTEGER NOT NULL,
                `trend` TEXT NOT NULL,
                `rawDt` TEXT,
                PRIMARY KEY(`timestamp`)
            )
            """.trimIndent()
        )
    }
}
