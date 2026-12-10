package com.example.btsallot.data.room.sync

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface SyncStateDao {
    @Query("SELECT lastSyncMillis FROM sync_state WHERE syncKey = :syncKey ")
    suspend fun getLastSync(syncKey: String): Long?

    @Upsert
    suspend fun save(state: SyncStateEntity)

    // When the month changes, the old window's row is no longer needed
    @Query("DELETE FROM sync_state WHERE syncKey LIKE 'duties_windlow_%'" +
            "AND syncKey != :currentKey")
    suspend fun deleteOldDutyWindows(currentKey: String)

    // On logout
    @Query("DELETE FROM sync_state")
    suspend fun clearAll()
}