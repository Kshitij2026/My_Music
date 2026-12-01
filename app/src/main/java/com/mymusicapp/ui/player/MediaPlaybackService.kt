package com.mymusicapp.ui.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.mymusicapp.MyMusicApplication
import com.mymusicapp.R
import com.mymusicapp.data.Constants
import com.mymusicapp.data.api.ApiModule
import com.mymusicapp.data.api.YouTubeChunkedDataSource
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.repository.ResolvedStream
import com.mymusicapp.data.repository.Result
import com.mymusicapp.data.repository.normalizeForMatch
import com.mymusicapp.ui.main.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
class MediaPlaybackService : MediaSessionService() {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var notificationManager: NotificationManager? = null
    private var resolveJob: Job? = null
    private var artworkJob: Job? = null
    private var relatedJob: Job? = null
    private var videoSwitchJob: Job? = null
    private var recoveryJob: Job? = null
    private var recoveryAttemptsForCurrentTrack = 0

    private var currentTrack: Track? = null
    private var currentArtworkBitmap: Bitmap? = null
    private var currentArtworkUrl: String? = null
    private var currentSearchContext: String? = null
    private var videoModeEnabled = false
    private var currentHasVideo = false
    private val sessionPlayedKeys = mutableSetOf<String>()
    private var trackQueue: MutableList<Track> = mutableListOf()
    private var currentQueueIndex = 0
    private var shuffleMode = false
    private var repeatMode = Player.REPEAT_MODE_OFF
    private var isForegroundStarted = false

    private var playbackStateListener: ((PlaybackState) -> Unit)? = null
    private var currentTrackListener: ((Track?) -> Unit)? = null
    private var queueListener: ((List<Track>, Int) -> Unit)? = null
    private var errorListener: ((String?) -> Unit)? = null
    private var videoAvailableListener: ((Boolean) -> Unit)? = null

    enum class PlaybackState {
        IDLE,
        BUFFERING,
        PLAYING,
        PAUSED,
        ENDED,
        ERROR
    }

    inner class LocalBinder : Binder() {
        fun getService(): MediaPlaybackService = this@MediaPlaybackService
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
        initializePlayer()
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Resilient streaming OkHttp client + bounded YouTube range chunks + load retry policy
        val dataSourceFactory = YouTubeChunkedDataSource.Factory(
            OkHttpDataSource.Factory(ApiModule.streamingOkHttpClient)
                .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
        )

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2000, 15000, 250, 600)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
            )
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_IDLE -> notifyPlaybackState(PlaybackState.IDLE)
                    Player.STATE_BUFFERING -> notifyPlaybackState(PlaybackState.BUFFERING)
                    Player.STATE_READY -> {
                        if (player.playWhenReady) {
                            notifyPlaybackState(PlaybackState.PLAYING)
                        } else {
                            notifyPlaybackState(PlaybackState.PAUSED)
                        }
                    }
                    Player.STATE_ENDED -> {
                        notifyPlaybackState(PlaybackState.ENDED)
                        handleTrackEnded()
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player.playbackState == Player.STATE_READY) {
                    notifyPlaybackState(if (isPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = currentTrack
                if (track != null && recoveryAttemptsForCurrentTrack < 2) {
                    attemptStreamRecovery(track, player)
                } else {
                    notifyPlaybackState(PlaybackState.ERROR)
                    errorListener?.invoke(error.localizedMessage ?: "Playback failed")
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0 && !currentHasVideo) {
                    currentHasVideo = true
                    videoAvailableListener?.invoke(true)
                }
            }
        })

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Wrap ExoPlayer so Android SystemUI / Media3 notification always sees Next & Previous enabled
        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands()
                    .buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                    )
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = true

            override fun hasPreviousMediaItem(): Boolean = trackQueue.isNotEmpty()

            override fun seekToNext() {
                playNext()
            }

            override fun seekToNextMediaItem() {
                playNext()
            }

            override fun seekToPrevious() {
                playPrevious()
            }

            override fun seekToPreviousMediaItem() {
                playPrevious()
            }
        }

        val session = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityIntent)
            .build()

        exoPlayer = player
        mediaSession = session
        addSession(session)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            Constants.ACTION_PLAY -> exoPlayer?.play()
            Constants.ACTION_PAUSE -> exoPlayer?.pause()
            Constants.ACTION_TOGGLE_PLAYBACK -> playPause()
            Constants.ACTION_NEXT -> playNext()
            Constants.ACTION_PREVIOUS -> playPrevious()
            Constants.ACTION_STOP -> {
                exoPlayer?.stop()
                stopForegroundCompat(removeNotification = true)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == SERVICE_INTERFACE) {
            super.onBind(intent)
        } else {
            binder
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopForegroundCompat(removeNotification = true)
            stopSelf()
        }
    }

    fun playTrack(
        track: Track,
        queue: List<Track> = emptyList(),
        startIndex: Int = 0,
        searchContext: String? = null,
        internalAdvance: Boolean = false
    ) {
        relatedJob?.cancel()
        videoSwitchJob?.cancel()
        recoveryJob?.cancel()
        recoveryAttemptsForCurrentTrack = 0
        currentSearchContext = searchContext?.trim()?.takeIf { it.isNotBlank() }

        if (!internalAdvance && queue.isNotEmpty()) {
            sessionPlayedKeys.clear()
        }

        if (queue.isNotEmpty()) {
            trackQueue = queue.toMutableList()
            currentQueueIndex = startIndex.coerceIn(0, trackQueue.lastIndex)
        } else {
            val existingIdx = trackQueue.indexOfFirst { it.id == track.id }
            if (existingIdx >= 0) {
                currentQueueIndex = existingIdx
            } else {
                sessionPlayedKeys.clear()
                trackQueue = mutableListOf(track)
                currentQueueIndex = 0
            }
        }

        normalizeForMatch(track.title).takeIf { it.isNotBlank() }?.let { sessionPlayedKeys.add(it) }
        currentTrack = track
        currentHasVideo = false
        videoAvailableListener?.invoke(false)
        promoteToForeground()
        loadNotificationArtwork(track.artworkUrl)
        notifyTrackChanged(track)
        notifyQueueChanged()
        notifyPlaybackState(PlaybackState.BUFFERING)
        errorListener?.invoke(null)

        resolveJob?.cancel()
        resolveJob = serviceScope.launch {
            val repository = (application as MyMusicApplication).getRepository()
            launch(Dispatchers.IO) { runCatching { repository.recordTrackPlayed(track) } }
            val upcomingNow = trackQueue.drop(currentQueueIndex + 1).take(2)
            if (upcomingNow.isNotEmpty()) {
                repository.prefetchTracks(upcomingNow)
            }
            val resolvedResult = withContext(Dispatchers.IO) {
                if (videoModeEnabled) {
                    val videoRes = repository.resolveVideoStream(track)
                    if (videoRes is Result.Success) videoRes else repository.resolveStream(track)
                } else {
                    repository.resolveStream(track)
                }
            }

            when (resolvedResult) {
                is Result.Success -> {
                    val resolved = resolvedResult.value
                    val resolvedTrack = track.copy(
                        streamUrl = resolved.url,
                        isPreviewOnly = resolved.isPreviewOnly,
                        streamQualityLabel = resolved.qualityLabel
                    )
                    currentTrack = resolvedTrack
                    currentHasVideo = resolved.hasVideo
                    videoAvailableListener?.invoke(currentHasVideo)
                    if (currentQueueIndex in trackQueue.indices) {
                        trackQueue[currentQueueIndex] = resolvedTrack
                    }
                    notifyTrackChanged(resolvedTrack)
                    exoPlayer?.let { player ->
                        player.setMediaSource(buildPlaybackMediaSource(resolved, resolvedTrack))
                        player.prepare()
                        player.playWhenReady = true
                    }

                    // Pre-resolve the next 2 tracks in the queue so Next/Auto-advance is instant
                    val upcoming = trackQueue.drop(currentQueueIndex + 1).take(2)
                    if (upcoming.isNotEmpty()) {
                        repository.prefetchTracks(upcoming)
                    }

                    // Auto-populate Up Next with fresh, unplayed related tracks so queue never loops
                    if (trackQueue.size - 1 - currentQueueIndex < 4) {
                        val seedForChain = if (sessionPlayedKeys.size > 3) {
                            trackQueue.lastOrNull() ?: resolvedTrack
                        } else {
                            resolvedTrack
                        }
                        ensureUpcomingQueue(seedForChain, currentSearchContext)
                    }
                }
                is Result.Failure -> {
                    notifyPlaybackState(PlaybackState.ERROR)
                    errorListener?.invoke(resolvedResult.exception.message ?: "Unable to stream track")
                }
            }
        }
    }

    private fun buildExcludeTitleKeys(): Set<String> {
        val keys = mutableSetOf<String>()
        trackQueue.forEach { normalizeForMatch(it.title).takeIf { k -> k.isNotBlank() }?.let(keys::add) }
        keys.addAll(sessionPlayedKeys)
        return keys
    }

    private fun ensureUpcomingQueue(seedTrack: Track, searchCtx: String?) {
        relatedJob?.cancel()
        relatedJob = serviceScope.launch {
            val repository = (application as MyMusicApplication).getRepository()
            val excludeKeys = buildExcludeTitleKeys()
            val related = withContext(Dispatchers.IO) {
                repository.getRelatedTracks(seedTrack, 12, searchCtx, excludeKeys)
            }
            ensureActive()
            if (related.isEmpty()) return@launch

            val existingTitles = buildExcludeTitleKeys().toMutableSet()
            val additions = related.filter { candidate ->
                val normTitle = normalizeForMatch(candidate.title)
                normTitle.isNotBlank() && existingTitles.add(normTitle)
            }

            if (additions.isNotEmpty()) {
                trackQueue.addAll(additions)
                notifyQueueChanged()
                repository.prefetchTracks(trackQueue.drop(currentQueueIndex + 1).take(2))
            }
        }
    }

    private fun attemptStreamRecovery(track: Track, player: ExoPlayer) {
        val attempt = ++recoveryAttemptsForCurrentTrack
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady
        notifyPlaybackState(PlaybackState.BUFFERING)
        errorListener?.invoke(null)

        recoveryJob?.cancel()
        recoveryJob = serviceScope.launch {
            val repository = (application as MyMusicApplication).getRepository()
            val recoveredResult = withContext(Dispatchers.IO) {
                repository.invalidateStreamCache(track)
                if (attempt == 1) {
                    repository.resolveStream(track)
                } else {
                    repository.resolveFallbackStream(track)
                }
            }
            ensureActive()

            if (currentTrack?.id != track.id) return@launch

            when (recoveredResult) {
                is Result.Success -> {
                    val resolved = recoveredResult.value
                    val updated = track.copy(
                        streamUrl = resolved.url,
                        isPreviewOnly = resolved.isPreviewOnly,
                        streamQualityLabel = resolved.qualityLabel
                    )
                    currentTrack = updated
                    currentHasVideo = resolved.hasVideo
                    videoAvailableListener?.invoke(currentHasVideo)
                    if (currentQueueIndex in trackQueue.indices) {
                        trackQueue[currentQueueIndex] = updated
                    }
                    notifyTrackChanged(updated)
                    player.setMediaSource(buildPlaybackMediaSource(resolved, updated))
                    if (resumePos > 1000L) {
                        player.seekTo(resumePos)
                    }
                    player.prepare()
                    player.playWhenReady = wasPlaying
                }
                is Result.Failure -> {
                    notifyPlaybackState(PlaybackState.ERROR)
                    errorListener?.invoke(recoveredResult.exception.message ?: "Playback stream failed")
                }
            }
        }
    }

    private fun handleTrackEnded() {
        when (repeatMode) {
            Player.REPEAT_MODE_ONE -> {
                exoPlayer?.seekTo(0)
                exoPlayer?.playWhenReady = true
            }
            else -> playNext()
        }
    }

    fun setVideoModeEnabled(enabled: Boolean) {
        if (videoModeEnabled == enabled) return
        videoModeEnabled = enabled
        val track = currentTrack ?: return

        if (enabled && !currentHasVideo) {
            videoSwitchJob?.cancel()
            videoSwitchJob = serviceScope.launch {
                val repository = (application as MyMusicApplication).getRepository()
                val videoResult = withContext(Dispatchers.IO) {
                    repository.resolveVideoStream(track)
                }
                ensureActive()
                if (videoResult is Result.Success) {
                    val resolved = videoResult.value
                    val resumePos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                    val wasPlaying = exoPlayer?.playWhenReady ?: true
                    val updated = track.copy(
                        streamUrl = resolved.url,
                        isPreviewOnly = resolved.isPreviewOnly,
                        streamQualityLabel = resolved.qualityLabel
                    )
                    currentTrack = updated
                    currentHasVideo = true
                    if (currentQueueIndex in trackQueue.indices) {
                        trackQueue[currentQueueIndex] = updated
                    }
                    notifyTrackChanged(updated)
                    videoAvailableListener?.invoke(true)
                    exoPlayer?.let { player ->
                        player.setMediaSource(buildPlaybackMediaSource(resolved, updated))
                        player.seekTo(resumePos)
                        player.prepare()
                        player.playWhenReady = wasPlaying
                    }
                }
            }
        } else if (!enabled) {
            videoSwitchJob?.cancel()
            currentHasVideo = false
            videoAvailableListener?.invoke(false)
        }
    }

    fun getExoPlayer(): ExoPlayer? = exoPlayer

    fun playPause() {
        exoPlayer?.let { player ->
            if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
                player.pause()
            } else {
                promoteToForeground()
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0)
                }
                player.playWhenReady = true
                player.play()
            }
        }
    }

    fun playNext() {
        if (trackQueue.isEmpty()) return

        if (repeatMode == Player.REPEAT_MODE_ALL) {
            currentQueueIndex = (currentQueueIndex + 1) % trackQueue.size
            playTrack(trackQueue[currentQueueIndex], trackQueue, currentQueueIndex, currentSearchContext, internalAdvance = true)
            return
        }

        // Advance only to genuinely unplayed upcoming songs instead of wrapping around
        val upcomingUnplayed = ((currentQueueIndex + 1)..trackQueue.lastIndex).filter { idx ->
            val normTitle = normalizeForMatch(trackQueue[idx].title)
            normTitle.isNotBlank() && normTitle !in sessionPlayedKeys
        }

        val chosenIndex = if (shuffleMode && upcomingUnplayed.isNotEmpty()) {
            upcomingUnplayed.random()
        } else {
            upcomingUnplayed.firstOrNull()
        }

        if (chosenIndex != null) {
            currentQueueIndex = chosenIndex
            playTrack(trackQueue[currentQueueIndex], trackQueue, currentQueueIndex, currentSearchContext, internalAdvance = true)
            return
        }

        // Queue reached end: fetch fresh unplayed songs instead of looping to track #0
        val seed = trackQueue.lastOrNull() ?: currentTrack ?: return
        val activeSearch = currentSearchContext
        relatedJob?.cancel()
        relatedJob = serviceScope.launch {
            val repository = (application as MyMusicApplication).getRepository()
            val excludeKeys = buildExcludeTitleKeys()
            val freshTracks = withContext(Dispatchers.IO) {
                repository.getRelatedTracks(seed, 12, activeSearch, excludeKeys)
            }
            ensureActive()
            val seen = excludeKeys.toMutableSet()
            val additions = freshTracks.filter { cand ->
                val normTitle = normalizeForMatch(cand.title)
                normTitle.isNotBlank() && seen.add(normTitle)
            }
            if (additions.isNotEmpty()) {
                val startOfNew = trackQueue.size
                trackQueue.addAll(additions)
                notifyQueueChanged()
                currentQueueIndex = startOfNew
                playTrack(trackQueue[currentQueueIndex], trackQueue, currentQueueIndex, activeSearch, internalAdvance = true)
            }
        }
    }

    fun playPrevious() {
        if (trackQueue.isEmpty()) return

        if ((exoPlayer?.currentPosition ?: 0L) > 3000L) {
            exoPlayer?.seekTo(0)
            return
        }

        currentQueueIndex = if (currentQueueIndex > 0) {
            currentQueueIndex - 1
        } else if (repeatMode == Player.REPEAT_MODE_ALL) {
            trackQueue.lastIndex
        } else {
            0
        }

        val prevTrack = trackQueue[currentQueueIndex]
        playTrack(prevTrack, trackQueue, currentQueueIndex, currentSearchContext, internalAdvance = true)
    }

    fun seekTo(position: Long) {
        exoPlayer?.seekTo(position.coerceAtLeast(0L))
    }

    fun setShuffleMode(enabled: Boolean) {
        shuffleMode = enabled
    }

    fun setRepeatMode(mode: Int) {
        repeatMode = mode
    }

    fun setVolume(volume: Float) {
        exoPlayer?.volume = volume.coerceIn(0f, 1f)
    }

    fun addToQueue(track: Track, index: Int? = null) {
        if (index != null && index in 0..trackQueue.size) {
            trackQueue.add(index, track)
        } else {
            trackQueue.add(track)
        }
        notifyQueueChanged()
    }

    fun removeFromQueue(index: Int) {
        if (index in trackQueue.indices) {
            trackQueue.removeAt(index)
            if (index <= currentQueueIndex && currentQueueIndex > 0) {
                currentQueueIndex--
            }
            notifyQueueChanged()
        }
    }

    fun clearQueue() {
        trackQueue.clear()
        currentQueueIndex = 0
        notifyQueueChanged()
    }

    fun getCurrentTrack(): Track? = currentTrack
    fun getQueue(): List<Track> = trackQueue.toList()
    fun getCurrentQueueIndex(): Int = currentQueueIndex
    fun getCurrentPosition(): Long = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
    fun getDuration(): Long {
        val playerDuration = exoPlayer?.duration ?: C.TIME_UNSET
        return if (playerDuration != C.TIME_UNSET && playerDuration > 0) {
            playerDuration
        } else {
            currentTrack?.duration ?: 0L
        }
    }

    fun getPlaybackState(): PlaybackState {
        val player = exoPlayer ?: return PlaybackState.IDLE
        return when (player.playbackState) {
            Player.STATE_IDLE -> PlaybackState.IDLE
            Player.STATE_BUFFERING -> PlaybackState.BUFFERING
            Player.STATE_READY -> if (player.playWhenReady) PlaybackState.PLAYING else PlaybackState.PAUSED
            Player.STATE_ENDED -> PlaybackState.ENDED
            else -> PlaybackState.IDLE
        }
    }

    fun getShuffleMode(): Boolean = shuffleMode
    fun getRepeatMode(): Int = repeatMode

    fun setPlaybackStateListener(listener: (PlaybackState) -> Unit) {
        playbackStateListener = listener
        listener(getPlaybackState())
    }

    fun setCurrentTrackListener(listener: (Track?) -> Unit) {
        currentTrackListener = listener
        listener(currentTrack)
    }

    fun setQueueListener(listener: (List<Track>, Int) -> Unit) {
        queueListener = listener
        listener(trackQueue.toList(), currentQueueIndex)
    }

    fun setErrorListener(listener: (String?) -> Unit) {
        errorListener = listener
    }

    fun setVideoAvailableListener(listener: (Boolean) -> Unit) {
        videoAvailableListener = listener
        listener(currentHasVideo)
    }

    private fun notifyPlaybackState(state: PlaybackState) {
        playbackStateListener?.invoke(state)
        if (currentTrack != null) {
            updateNotification()
        }
    }

    private fun notifyTrackChanged(track: Track?) {
        currentTrackListener?.invoke(track)
        if (track != null) {
            updateNotification()
        }
    }

    private fun notifyQueueChanged() {
        queueListener?.invoke(trackQueue.toList(), currentQueueIndex)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.NOTIFICATION_CHANNEL_ID,
                Constants.NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Nothing Music playback controls"
                setSound(null, null)
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun promoteToForeground() {
        val serviceIntent = Intent(this, MediaPlaybackService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, Constants.NOTIFICATION_ID, notification, fgsType)
        isForegroundStarted = true
    }

    private fun stopForegroundCompat(removeNotification: Boolean) {
        if (!isForegroundStarted) return
        ServiceCompat.stopForeground(
            this,
            if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH
        )
        isForegroundStarted = false
    }

    private fun updateNotification() {
        if (!isForegroundStarted && exoPlayer?.playWhenReady == true) {
            promoteToForeground()
            return
        }
        if (isForegroundStarted) {
            notificationManager?.notify(Constants.NOTIFICATION_ID, buildNotification())
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildNotification(): Notification {
        val track = currentTrack
        val state = getPlaybackState()
        val isPlayingOrBuffering = state == PlaybackState.PLAYING || state == PlaybackState.BUFFERING

        val contentIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseAction = if (isPlayingOrBuffering) {
            createAction(R.drawable.ic_pause, "Pause", Constants.ACTION_PAUSE)
        } else {
            createAction(R.drawable.ic_play, "Play", Constants.ACTION_PLAY)
        }

        val builder = NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle(track?.title ?: getString(R.string.app_name))
            .setContentText(track?.artist ?: "Nothing Music")
            .setSubText(track?.album?.takeIf { it.isNotBlank() })
            .setLargeIcon(currentArtworkBitmap)
            .setContentIntent(contentIntent)
            .setOngoing(isPlayingOrBuffering)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(createAction(R.drawable.ic_skip_previous, "Previous", Constants.ACTION_PREVIOUS))
            .addAction(playPauseAction)
            .addAction(createAction(R.drawable.ic_skip_next, "Next", Constants.ACTION_NEXT))

        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        return builder.build()
    }

    private fun createAction(iconRes: Int, title: String, action: String): NotificationCompat.Action {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            this.action = action
        }
        val pendingIntent = PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action(iconRes, title, pendingIntent)
    }

    private fun loadNotificationArtwork(url: String?) {
        if (url.isNullOrBlank()) {
            currentArtworkUrl = null
            currentArtworkBitmap = null
            return
        }
        if (url == currentArtworkUrl && currentArtworkBitmap != null) return

        currentArtworkUrl = url
        artworkJob?.cancel()
        artworkJob = serviceScope.launch(Dispatchers.IO) {
            val bitmap = try {
                val request = ImageRequest.Builder(this@MediaPlaybackService)
                    .data(url)
                    .size(256, 256)
                    .allowHardware(false)
                    .build()
                val result = applicationContext.imageLoader.execute(request)
                if (result is SuccessResult) result.image.toBitmap() else null
            } catch (_: Exception) {
                null
            }
            if (bitmap != null && currentArtworkUrl == url) {
                currentArtworkBitmap = bitmap
                withContext(Dispatchers.Main.immediate) {
                    updateNotification()
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildPlaybackMediaSource(resolved: ResolvedStream, track: Track): MediaSource {
        val ua = resolved.userAgent
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val httpFactory = YouTubeChunkedDataSource.Factory(
            OkHttpDataSource.Factory(ApiModule.streamingOkHttpClient)
                .setUserAgent(ua)
        )
        val sourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(httpFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))

        val primaryItem = createMediaItem(track, resolved.url)
        val primarySource = sourceFactory.createMediaSource(primaryItem)

        val pairedAudio = resolved.pairedAudioUrl
        return if (!pairedAudio.isNullOrBlank()) {
            val audioSource = sourceFactory.createMediaSource(createMediaItem(track, pairedAudio))
            MergingMediaSource(true, true, primarySource, audioSource)
        } else {
            primarySource
        }
    }

    private fun createMediaItem(track: Track, streamUri: String): MediaItem {
        val artworkUri = track.artworkUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        return MediaItem.Builder()
            .setUri(streamUri)
            .setMediaId(track.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(artworkUri)
                    .build()
            )
            .build()
    }

    override fun onDestroy() {
        resolveJob?.cancel()
        artworkJob?.cancel()
        relatedJob?.cancel()
        videoSwitchJob?.cancel()
        recoveryJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }
}
