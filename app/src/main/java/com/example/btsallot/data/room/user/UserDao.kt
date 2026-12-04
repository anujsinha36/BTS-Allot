package com.example.btsallot.data.room.user

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
@Dao
interface UserDao {
    @Upsert
    suspend fun cacheUsers(users: List<UserEntity>)

    @Query("DELETE FROM user_profile WHERE uid = :userId")
    suspend fun deleteUser(userId: String)

    @Query("SELECT * FROM user_profile")
    fun observeUsers(): Flow<List<UserEntity>>
}