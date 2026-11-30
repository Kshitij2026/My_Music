package com.mymusicapp

import android.app.Application
import androidx.room.Room
import com.mymusicapp.data.database.AppDatabase
import com.mymusicapp.data.repository.MusicRepository
import com.mymusicapp.data.api.ApiModule
import com.mymusicapp.data.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MyMusicApplication : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Database instance
    private lateinit var appDatabase: AppDatabase

    // Repository instance
    private lateinit var musicRepository: MusicRepository

    // API Module
    private lateinit var apiModule: ApiModule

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

        // Initialize API module
        apiModule = ApiModule()

        // Initialize repository
        musicRepository = MusicRepository(
            apiModule = apiModule,
            appDatabase = appDatabase,
            coroutineScope = scope
        )
    }

    fun getDatabase(): AppDatabase = appDatabase

    fun getRepository(): MusicRepository = musicRepository

    fun getApiModule(): ApiModule = apiModule

    override fun onTerminate() {
        scope.coroutineContext.cancelChildren()
        super.onTerminate()
    }
}