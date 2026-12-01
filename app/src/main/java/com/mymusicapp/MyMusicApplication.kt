package com.mymusicapp

import android.app.Application
import com.mymusicapp.data.api.YouTubeExtractorHelper
import com.mymusicapp.data.database.AppDatabase
import com.mymusicapp.data.repository.MusicRepository
import com.mymusicapp.data.repository.MusicRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
        appDatabase = AppDatabase.getDatabase(this)

        // Initialize repository
        musicRepository = MusicRepositoryImpl(
            context = this,
            database = appDatabase,
            scope = scope
        )

        // Pre-initialize NewPipeExtractor on IO so first song play has zero init lag
        scope.launch(Dispatchers.IO) {
            runCatching { YouTubeExtractorHelper.ensureInitialized() }
        }
    }

    fun getDatabase(): AppDatabase = appDatabase

    fun getRepository(): MusicRepository = musicRepository

    override fun onTerminate() {
        supervisorJob.cancel()
        super.onTerminate()
    }
}