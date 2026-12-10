package com.example.btsallot.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.btsallot.data.repository.AuthRepositoryImpl
import com.example.btsallot.domain.repository.DutyRepository
import com.example.btsallot.data.repository.DutyRepositoryImpl
import com.example.btsallot.data.room.application.ApplicationDao
import com.example.btsallot.data.room.duty.DutyDao
import com.example.btsallot.data.room.duty.DutyDatabase
import com.example.btsallot.data.room.sync.SyncStateDao
import com.example.btsallot.data.room.user.UserDao
import com.example.btsallot.domain.repository.AuthRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideFirestore(): FirebaseFirestore = Firebase.firestore

    @Provides
    @Singleton
    fun providesFirebaseAuth(): FirebaseAuth = Firebase.auth

    @Provides
    @Singleton
    fun providesUserDao(database: DutyDatabase): UserDao{
        return database.userDao()
    }

    @Provides
    @Singleton
    fun providesAuthRepository(
        @ApplicationContext context: Context,
        auth: FirebaseAuth,
        firestore: FirebaseFirestore,
        userDao: UserDao
    ): AuthRepository{
        return AuthRepositoryImpl(context, auth, firestore, userDao = userDao)
    }

    private val MIGRATION_2_3 = object : Migration(2,3){
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS 'user_profile' (
                'uid' TEXT NOT NULL,
                'name' TEXT NOT NULL,
                'email' TEXT NOT NULL,
                'role' TEXT NOT NULL,
                'photoUrl' TEXT,
                PRIMARY KEY('uid')
                )
                """.trimIndent()
            )
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DutyDatabase{
        return Room.databaseBuilder(
                context = context,
                klass = DutyDatabase::class.java,
                name = "duties", // name of complete db in phone storage
            )
           .fallbackToDestructiveMigration(true) //  to avoid crashes on schema changes only applicable in development
            //for production
            .addMigrations(MIGRATION_2_3)
            .build()
    }

    @Provides
    @Singleton
    fun provideDutyDao(database: DutyDatabase): DutyDao{
        return database.dutyDao()
    }

    @Provides
    @Singleton
    fun provideApplicationDao(database: DutyDatabase): ApplicationDao{
        return database.applicationDao()
    }

    @Provides
    @Singleton
    fun providesSyncStateDao(database: DutyDatabase): SyncStateDao{
        return database.syncStateDao()
    }

    @Provides
    @Singleton
    fun provideDutyRepository(dutyDao: DutyDao, firebaseDB: FirebaseFirestore,
                              applicationDao: ApplicationDao, syncStateDao: SyncStateDao): DutyRepository{
        return DutyRepositoryImpl(dutyDao = dutyDao,
            firestoreDB = firebaseDB, applicationDao = applicationDao,
            syncStateDao = syncStateDao
            )
    }

}