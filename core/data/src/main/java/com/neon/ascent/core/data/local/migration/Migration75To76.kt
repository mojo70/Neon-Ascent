package com.neon.ascent.core.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_75_76 = object : Migration(75, 76) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `user_routine_customizations` (
                `routineId` TEXT NOT NULL PRIMARY KEY,
                `customExercisesJson` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("ALTER TABLE `set_logs` ADD COLUMN `isAutoIncremented` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `set_logs` ADD COLUMN `autoIncrementReason` TEXT DEFAULT NULL")
    }
}
