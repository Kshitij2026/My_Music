package com.mymusicapp.data

object Constants {
    // API Base URLs
    const val ITUNES_BASE_URL = "https://itunes.apple.com/"

    // Piped instances (public instances with fallback)
    val PIPED_INSTANCES = listOf(
        "https://api.piped.private.coffee/",
        "https://pipedapi.kavin.rocks/",
        "https://pipedapi.adminforge.de/",
        "https://piped-api.garudalinux.org/",
        "https://piped.mha.fi/"
    )

    // Invidious instances (public instances with fallback)
    val INVIDIOUS_INSTANCES = listOf(
        "https://yewtu.be/",
        "https://inv.nadeko.net/",
        "https://invidious.nerdvpn.de/",
        "https://invidious.fdn.fr/",
        "https://invidious.projectsegfau.lt/"
    )

    const val LRCLIB_BASE_URL = "https://lrclib.net/"
    const val JIOSAAVN_BASE_URL = "https://saavn.dev/api/"
    const val DEEZER_BASE_URL = "https://api.deezer.com/"

    // App Configuration
    const val DEFAULT_SEARCH_LIMIT = 50
    const val MAX_SEARCH_RESULTS = 100
    const val ARTWORK_SIZE_LARGE = 600
    const val ARTWORK_SIZE_MEDIUM = 300
    const val ARTWORK_SIZE_SMALL = 100

    // Download Configuration
    const val DOWNLOAD_CHUNK_SIZE = 1024 * 1024 // 1MB
    const val MAX_CONCURRENT_DOWNLOADS = 3
    const val DOWNLOAD_TIMEOUT_SECONDS = 300
    const val DOWNLOAD_RETRY_COUNT = 3
    const val DOWNLOAD_RETRY_DELAY_MS = 2000

    // Player Configuration
    const val BUFFER_DURATION_MS = 10000
    const val MIN_BUFFER_MS = 5000
    const val MAX_BUFFER_MS = 30000

    // Database
    const val DATABASE_NAME = "mymusicapp.db"
    const val DATABASE_VERSION = 3

    // WorkManager
    const val DOWNLOAD_WORK_TAG = "download_track_work"
    const val DOWNLOAD_WORK_UNIQUE_NAME = "download_track_%s"

    // Notification
    const val NOTIFICATION_CHANNEL_ID = "media_playback"
    const val NOTIFICATION_CHANNEL_NAME = "Media Playback"
    const val NOTIFICATION_ID = 1001

    // Keys for SharedPreferences
    const val PREF_THEME_MODE = "theme_mode"
    const val PREF_GLASS_EFFECT = "glass_effect_enabled"
    const val PREF_AMBIENT_MODE = "ambient_mode_enabled"
    const val PREF_VIDEO_MODE = "video_mode_enabled"
    const val PREF_SELECTED_GENRES = "selected_genres"
    const val PREF_RECENT_SEARCHES = "recent_searches"
    const val PREF_SHUFFLE_MODE = "shuffle_mode"
    const val PREF_REPEAT_MODE = "repeat_mode"
    const val PREF_SLEEP_TIMER = "sleep_timer"
    const val PREF_EQUALIZER_ENABLED = "equalizer_enabled"
    const val PREF_LAST_PLAYED_TRACK = "last_played_track"
    const val PREF_PLAYBACK_POSITION = "playback_position"
    const val PREF_PIPED_INSTANCE_INDEX = "piped_instance_index"
    const val PREF_INVIDIOUS_INSTANCE_INDEX = "invidious_instance_index"

    // Theme Modes
    enum class ThemeMode {
        SYSTEM,
        LIGHT,
        DARK
    }

    // Media Keys
    const val MEDIA_ID_PREFIX = "track_"
    const val MEDIA_ID_SEPARATOR = "|"

    // Intents
    const val ACTION_PLAY = "com.mymusicapp.ACTION_PLAY"
    const val ACTION_PAUSE = "com.mymusicapp.ACTION_PAUSE"
    const val ACTION_NEXT = "com.mymusicapp.ACTION_NEXT"
    const val ACTION_PREVIOUS = "com.mymusicapp.ACTION_PREVIOUS"
    const val ACTION_TOGGLE_PLAYBACK = "com.mymusicapp.ACTION_TOGGLE_PLAYBACK"
    const val ACTION_STOP = "com.mymusicapp.ACTION_STOP"

    // Extras
    const val EXTRA_TRACK_ID = "track_id"
    const val EXTRA_TRACK_QUEUE = "track_queue"
    const val EXTRA_QUEUE_INDEX = "queue_index"
}