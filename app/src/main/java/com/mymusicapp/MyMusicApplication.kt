package com.mymusicapp

import android.app.Application
import androidx.room.Room
import com.mymusicapp.data.database.AppDatabase
import com.mymusicapp.data.repository.MusicRepository
import com.mymusicapp.data.repository.MusicRepositoryImpl
import com.mymusicapp.data.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MyMusicApplication : Application() {

    private val supervisorJob = SupervisorJob()
    private val scope = CoroutineScope(supervisorJob + Dispatchers.Main.immediate)

    // Database instance
    private lateinit var appDatabase: AppDatabase

    // Repository instance
    private lateinit var musicRepository: MusicRepository

    companion object {
        @Suppress("UNUSED_PARAMETER")
        private var INSTANCE: MyMusicApplication? = null

        fun getInstance(): MyMusicApplication = INSTANCE!!
    }

    override fun onCreate() {
        super.onCreate()
        INSTANCE = this

        // Initialize database
        appDatabase = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            Constants.DATABASE_NAME
        ).build()

        // Initialize repository
        musicRepository = MusicRepositoryImpl(
            context = this,
            database = appDatabase,
            scope = scope
        )
    }

    fun getDatabase(): AppDatabase = appDatabase

    fun getRepository(): MusicRepository = musicRepository

    override fun onTerminate() {
        supervisorJob.cancel()
        super.onTerminate()
    }
}