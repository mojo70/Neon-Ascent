package com.neon.ascent.core.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_77_78 = object : Migration(77, 78) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'NATIVE'")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `heavy_exercise_mappings` (
                `normalizedTitle` TEXT NOT NULL,
                `rawTitle` TEXT NOT NULL,
                `exerciseId` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`normalizedTitle`)
            )
            """.trimIndent()
        )
    }
}
