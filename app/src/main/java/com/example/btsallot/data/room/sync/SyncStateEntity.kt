package com.example.btsallot.data.room.sync

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    val syncKey: String,
    val lastSyncMillis: Long  // Firestore server time of new doc saved
)
