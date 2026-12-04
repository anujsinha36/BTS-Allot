package com.example.btsallot.data.room.duty

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.btsallot.data.room.application.ApplicationDao
import com.example.btsallot.data.room.application.DutyApplicationEntity
import com.example.btsallot.data.room.user.UserDao
import com.example.btsallot.data.room.user.UserEntity

@Database(
    entities = [
        DutyEntity::class,
        DutyApplicationEntity::class,
        UserEntity::class
    ],
    version = 3
)

abstract class DutyDatabase: RoomDatabase() {
    abstract fun dutyDao(): DutyDao
    abstract fun applicationDao(): ApplicationDao
    abstract fun userDao(): UserDao
}