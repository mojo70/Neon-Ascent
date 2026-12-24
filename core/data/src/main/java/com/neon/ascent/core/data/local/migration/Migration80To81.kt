package com.neon.ascent.core.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_80_81 = object : Migration(80, 81) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `glucose_accounts` (
                `id` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `displayName` TEXT,
                `enabled` INTEGER NOT NULL,
                `highThreshold` INTEGER NOT NULL,
                `lowThreshold` INTEGER NOT NULL,
                `urgentLowThreshold` INTEGER NOT NULL,
                `noDataTimeoutMinutes` INTEGER NOT NULL,
                `alarmsEnabled` INTEGER NOT NULL,
                `nightscoutEnabled` INTEGER NOT NULL,
                `nightscoutBaseUrl` TEXT NOT NULL,
                `nightscoutStaleThresholdMinutes` INTEGER NOT NULL,
                `shareCredentialsReentryPending` INTEGER NOT NULL,
                `nightscoutTokenReentryPending` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}
