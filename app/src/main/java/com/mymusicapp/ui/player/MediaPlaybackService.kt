package com.mymusicapp.ui.player

import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.mymusicapp.MyMusicApplication
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.repository.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaPlaybackService : MediaSessionService() {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var resolveJob: Job? = null

    private var currentTrack: Track? = null
    private var trackQueue: MutableList<Track> = mutableListOf()
    private var currentQueueIndex = 0
    private var shuffleMode = false
    private var repeatMode = Player.REPEAT_MODE_OFF

    private var playbackStateListener: ((PlaybackState) -> Unit)? = null
    private var currentTrackListener: ((Track?) -> Unit)? = null
    private var queueListener: ((List<Track>, Int) -> Unit)? = null
    private var errorListener: ((String?) -> Unit)? = null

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
        initializePlayer()
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(10000)

        // Tuned LoadControl for fast seamless playback start (~350ms instead of 2500ms default)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2500, 20000, 350, 800)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(httpDataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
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
                notifyPlaybackState(PlaybackState.ERROR)
                errorListener?.invoke(error.localizedMessage ?: "Playback failed")
            }
        })

        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this))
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

    fun playTrack(track: Track, queue: List<Track> = emptyList(), startIndex: Int = 0) {
        if (queue.isNotEmpty()) {
            trackQueue = queue.toMutableList()
            currentQueueIndex = startIndex.coerceIn(0, trackQueue.lastIndex)
        } else {
            val existingIdx = trackQueue.indexOfFirst { it.id == track.id }
            if (existingIdx >= 0) {
                currentQueueIndex = existingIdx
            } else {
                trackQueue = mutableListOf(track)
                currentQueueIndex = 0
            }
        }

        currentTrack = track
        notifyTrackChanged(track)
        notifyQueueChanged()
        notifyPlaybackState(PlaybackState.BUFFERING)
        errorListener?.invoke(null)

        resolveJob?.cancel()
        resolveJob = serviceScope.launch {
            val repository = (application as MyMusicApplication).getRepository()
            launch(Dispatchers.IO) { runCatching { repository.recordTrackPlayed(track) } }
            val resolvedResult = withContext(Dispatchers.IO) {
                repository.resolveStream(track)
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
                    if (currentQueueIndex in trackQueue.indices) {
                        trackQueue[currentQueueIndex] = resolvedTrack
                    }
                    notifyTrackChanged(resolvedTrack)
                    val mediaItem = createMediaItem(resolvedTrack, resolved.url)
                    exoPlayer?.let { player ->
                        player.setMediaItem(mediaItem)
                        player.prepare()
                        player.playWhenReady = true
                    }

                    // Pre-resolve the next 2 tracks in the queue so Next/Auto-advance is instant
                    val upcoming = trackQueue.drop(currentQueueIndex + 1).take(2)
                    if (upcoming.isNotEmpty()) {
                        repository.prefetchTracks(upcoming)
                    }
                }
                is Result.Failure -> {
                    notifyPlaybackState(PlaybackState.ERROR)
                    errorListener?.invoke(resolvedResult.exception.message ?: "Unable to stream track")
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
            Player.REPEAT_MODE_ALL -> {
                playNext()
            }
            else -> {
                if (currentQueueIndex < trackQueue.lastIndex || shuffleMode) {
                    playNext()
                }
            }
        }
    }

    fun playPause() {
        exoPlayer?.let { player ->
            if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
                player.pause()
            } else {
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

        currentQueueIndex = if (shuffleMode && trackQueue.size > 1) {
            var nextIdx = currentQueueIndex
            while (nextIdx == currentQueueIndex) {
                nextIdx = (trackQueue.indices).random()
            }
            nextIdx
        } else {
            (currentQueueIndex + 1) % trackQueue.size
        }

        val nextTrack = trackQueue[currentQueueIndex]
        playTrack(nextTrack, trackQueue, currentQueueIndex)
    }

    fun playPrevious() {
        if (trackQueue.isEmpty()) return

        if ((exoPlayer?.currentPosition ?: 0L) > 3000L) {
            exoPlayer?.seekTo(0)
            return
        }

        currentQueueIndex = if (shuffleMode && trackQueue.size > 1) {
            (trackQueue.indices).random()
        } else {
            (currentQueueIndex - 1 + trackQueue.size) % trackQueue.size
        }

        val prevTrack = trackQueue[currentQueueIndex]
        playTrack(prevTrack, trackQueue, currentQueueIndex)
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

    private fun notifyPlaybackState(state: PlaybackState) {
        playbackStateListener?.invoke(state)
    }

    private fun notifyTrackChanged(track: Track?) {
        currentTrackListener?.invoke(track)
    }

    private fun notifyQueueChanged() {
        queueListener?.invoke(trackQueue.toList(), currentQueueIndex)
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
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }
}
