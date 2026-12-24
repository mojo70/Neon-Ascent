package com.neon.ascent.core.data.glucose

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GlucoseAccountDao {

    @Query(
        """
        SELECT * FROM glucose_accounts
        ORDER BY CASE WHEN subject = 'SELF' THEN 0 ELSE 1 END,
                 LOWER(COALESCE(displayName, '')) ASC,
                 createdAt ASC,
                 id ASC
        """
    )
    fun observeAll(): Flow<List<GlucoseAccountEntity>>

    @Query(
        """
        SELECT * FROM glucose_accounts
        ORDER BY CASE WHEN subject = 'SELF' THEN 0 ELSE 1 END,
                 LOWER(COALESCE(displayName, '')) ASC,
                 createdAt ASC,
                 id ASC
        """
    )
    suspend fun getAll(): List<GlucoseAccountEntity>

    @Query("SELECT * FROM glucose_accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): GlucoseAccountEntity?

    @Query("SELECT * FROM glucose_accounts WHERE subject = 'SELF' LIMIT 1")
    suspend fun getSelf(): GlucoseAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: GlucoseAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(accounts: List<GlucoseAccountEntity>)

    @Query("DELETE FROM glucose_accounts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM glucose_accounts")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(accounts: List<GlucoseAccountEntity>) {
        clearAll()
        if (accounts.isNotEmpty()) {
            upsertAll(accounts)
        }
    }
}
