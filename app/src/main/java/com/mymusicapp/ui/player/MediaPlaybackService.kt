package com.mymusicapp.ui.player

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.OnLifecycleEvent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.MappingTrackSelector
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.media3.session.controller.SessionController
import coil3.image.BitmapCallback
import coil3.image.ImageLoader
import androidx.media3.common.MediaLibraryInfo
import com.mymusicapp.data.Constants
import com.mymusicapp.R
import com.mymusicapp.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@UnstableApi
class MediaPlaybackService : MediaSessionService(), LifecycleObserver {

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var notificationManager: android.app.NotificationManager? = null
    private var currentTrack: Track? = null
    private var trackQueue: MutableList<Track> = mutableListOf()
    private var currentQueueIndex = 0
    private var shuffleMode = false
    private var repeatMode = Player.REPEAT_MODE_OFF
    private val scope = CoroutineScope(Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())

    // Callbacks
    private var playbackStateListener: ((PlaybackState) -> Unit)? = null
    private var currentTrackListener: ((Track?) -> Unit)? = null
    private var queueListener: ((List<Track>, Int) -> Unit)? = null

    enum class PlaybackState {
        IDLE,
        BUFFERING,
        PLAYING,
        PAUSED,
        ENDED,
        ERROR
    }

    companion object {
        const val ACTION_UPDATE_NOTIFICATION = "com.mymusicapp.ACTION_UPDATE_NOTIFICATION"
    }

    override fun onCreate() {
        super.onCreate()
        initializePlayer()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        createNotificationChannel()
        lifecycle.addObserver(this)
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_START)
    fun onStart() {
        // Service started
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_STOP)
    fun onStop() {
        // Service stopped
    }

    private fun initializePlayer() {
        val trackSelector = DefaultTrackSelector(this)

        exoPlayer = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this))
            .build()

        exoPlayer?.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(@Player.State state: Int) {
                when (state) {
                    Player.STATE_IDLE -> notifyPlaybackState(PlaybackState.IDLE)
                    Player.STATE_BUFFERING -> notifyPlaybackState(PlaybackState.BUFFERING)
                    Player.STATE_READY -> {
                        if (exoPlayer?.playWhenReady == true) {
                            notifyPlaybackState(PlaybackState.PLAYING)
                        } else {
                            notifyPlaybackState(PlaybackState.PAUSED)
                        }
                    }
                    Player.STATE_ENDED -> {
                        notifyPlaybackState(PlaybackState.ENDED)
                        playNext()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                notifyPlaybackState(PlaybackState.ERROR)
                // Try next track on error
                handler.postDelayed({ playNext() }, 2000)
            }

            override fun onMediaItemTransition(@Nullable mediaItem: MediaItem?, @MediaItemTransitionReason reason: Int) {
                if (mediaItem != null) {
                    val index = trackQueue.indexOfFirst { it.id == mediaItem.mediaId }
                    if (index >= 0) {
                        currentQueueIndex = index
                        currentTrack = trackQueue[index]
                        notifyTrackChanged(currentTrack)
                    }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                // Speed changed
            }
        })

        // Create MediaSession
        val sessionToken = SessionToken(this, ComponentName(this, MediaPlaybackService::class.java))
        mediaSession = MediaSession.Builder(this, sessionToken)
            .setCallback(object : MediaSession.Callback() {
                override fun onPlay(controller: MediaController): SessionResult {
                    exoPlayer?.playWhenReady = true
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onPause(controller: MediaController): SessionResult {
                    exoPlayer?.pause()
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onSeekTo(controller: MediaController, pos: Long): SessionResult {
                    exoPlayer?.seekTo(pos)
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onSkipToNext(controller: MediaController): SessionResult {
                    playNext()
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onSkipToPrevious(controller: MediaController): SessionResult {
                    playPrevious()
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onSetShuffleMode(controller: MediaController, shuffleModeEnabled: Boolean): SessionResult {
                    shuffleMode = shuffleModeEnabled
                    exoPlayer?.shuffleModeEnabled = shuffleModeEnabled
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onSetRepeatMode(controller: MediaController, repeatMode: Int): SessionResult {
                    MediaPlaybackService.this.repeatMode = repeatMode
                    exoPlayer?.repeatMode = repeatMode
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onAddMediaItem(
                    controller: MediaController,
                    mediaItem: MediaItem,
                    index: Int
                ): SessionResult {
                    val track = trackQueue.find { it.id == mediaItem.mediaId }
                    track?.let { addToQueue(it, index) }
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }

                override fun onRemoveMediaItem(controller: MediaController, index: Int): SessionResult {
                    if (index >= 0 && index < trackQueue.size) {
                        removeFromQueue(index)
                    }
                    return SessionResult(SessionResult.RESULT_SUCCESS)
                }
            })
            .setSessionCommandGroup(
                SessionCommandGroup.builder()
                    .setPlay(SessionCommand.COMMAND_CODE_PLAY)
                    .setPause(SessionCommand.COMMAND_CODE_PAUSE)
                    .setSeekTo(SessionCommand.COMMAND_CODE_SEEK_TO)
                    .setSkipToNext(SessionCommand.COMMAND_CODE_SKIP_TO_NEXT)
                    .setSkipToPrevious(SessionCommand.COMMAND_CODE_SKIP_TO_PREVIOUS)
                    .setShuffleModeEnabled(SessionCommand.COMMAND_CODE_SET_SHUFFLE_MODE)
                    .setRepeatMode(SessionCommand.COMMAND_CODE_SET_REPEAT_MODE)
                    .setAddMediaItem(SessionCommand.COMMAND_CODE_ADD_MEDIA_ITEM)
                    .setRemoveMediaItem(SessionCommand.COMMAND_CODE_REMOVE_MEDIA_ITEM)
                    .build()
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                Constants.NOTIFICATION_CHANNEL_ID,
                Constants.NOTIFICATION_CHANNEL_NAME,
                android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Media playback controls"
                setSound(null, null)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    override fun onGetSession(sessionController: SessionController): SessionResult {
        return SessionResult.ResultSuccess.mediaSessionToken(mediaSession?.sessionToken ?: SessionToken.Builder(sessionController, ComponentName(this, MediaPlaybackService::class.java)).build())
    }

    // Public API
    fun playTrack(track: Track, queue: List<Track> = emptyList(), startIndex: Int = 0) {
        trackQueue = queue.toMutableList()
        if (trackQueue.isEmpty()) {
            trackQueue.add(track)
            currentQueueIndex = 0
        } else {
            currentQueueIndex = startIndex
        }
        currentTrack = track

        val mediaItem = createMediaItem(track)
        exoPlayer?.setMediaItem(mediaItem)
        exoPlayer?.prepare()
        exoPlayer?.playWhenReady = true

        notifyTrackChanged(track)
        notifyQueueChanged()
        startForeground()
    }

    fun playPause() {
        exoPlayer?.let { player ->
            if (player.playWhenReady) {
                player.pause()
            } else {
                player.playWhenReady = true
            }
        }
    }

    fun playNext() {
        if (trackQueue.isEmpty()) return

        if (shuffleMode) {
            currentQueueIndex = (0 until trackQueue.size).random()
        } else {
            currentQueueIndex = (currentQueueIndex + 1) % trackQueue.size
        }

        val nextTrack = trackQueue[currentQueueIndex]
        playTrack(nextTrack, trackQueue, currentQueueIndex)
    }

    fun playPrevious() {
        if (trackQueue.isEmpty()) return

        if (exoPlayer?.currentPosition ?: 0 > 3000) {
            // Restart current track if more than 3 seconds played
            exoPlayer?.seekTo(0)
            return
        }

        if (shuffleMode) {
            currentQueueIndex = (0 until trackQueue.size).random()
        } else {
            currentQueueIndex = (currentQueueIndex - 1 + trackQueue.size) % trackQueue.size
        }

        val prevTrack = trackQueue[currentQueueIndex]
        playTrack(prevTrack, trackQueue, currentQueueIndex)
    }

    fun seekTo(position: Long) {
        exoPlayer?.seekTo(position)
    }

    fun setShuffleMode(enabled: Boolean) {
        shuffleMode = enabled
        exoPlayer?.shuffleModeEnabled = enabled
    }

    fun setRepeatMode(mode: Int) {
        repeatMode = mode
        exoPlayer?.repeatMode = mode
    }

    fun addToQueue(track: Track, index: Int? = null) {
        if (index != null && index >= 0 && index <= trackQueue.size) {
            trackQueue.add(index, track)
        } else {
            trackQueue.add(track)
        }
        notifyQueueChanged()
    }

    fun removeFromQueue(index: Int) {
        if (index >= 0 && index < trackQueue.size) {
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
    fun getCurrentPosition(): Long = exoPlayer?.currentPosition ?: 0
    fun getDuration(): Long = exoPlayer?.duration ?: 0
    fun isPlaying(): Boolean = exoPlayer?.playWhenReady == true && exoPlayer?.playbackState == Player.STATE_READY
    fun getPlaybackState(): PlaybackState {
        return when (exoPlayer?.playbackState) {
            Player.STATE_IDLE -> PlaybackState.IDLE
            Player.STATE_BUFFERING -> PlaybackState.BUFFERING
            Player.STATE_READY -> if (exoPlayer?.playWhenReady == true) PlaybackState.PLAYING else PlaybackState.PAUSED
            Player.STATE_ENDED -> PlaybackState.ENDED
            else -> PlaybackState.IDLE
        }
    }
    fun getShuffleMode(): Boolean = shuffleMode
    fun getRepeatMode(): Int = repeatMode

    fun setPlaybackStateListener(listener: (PlaybackState) -> Unit) {
        playbackStateListener = listener
    }

    fun setCurrentTrackListener(listener: (Track?) -> Unit) {
        currentTrackListener = listener
    }

    fun setQueueListener(listener: (List<Track>, Int) -> Unit) {
        queueListener = listener
    }

    private fun notifyPlaybackState(state: PlaybackState) {
        playbackStateListener?.invoke(state)
        updateNotification()
    }

    private fun notifyTrackChanged(track: Track?) {
        currentTrackListener?.invoke(track)
        updateNotification()
    }

    private fun notifyQueueChanged() {
        queueListener?.invoke(trackQueue.toList(), currentQueueIndex)
    }

    private fun createMediaItem(track: Track): MediaItem {
        val mediaItem = MediaItem.fromUri(track.streamUrl ?: track.downloadUrl ?: "")
            .buildUpon()
            .setMediaId(track.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(Uri.parse(track.artworkUrl))
                    .setDurationMs(track.duration)
                    .build()
            )
            .build()
        return mediaItem
    }

    private fun startForeground() {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(Constants.NOTIFICATION_ID, notification, Constants.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(Constants.NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val notification = createNotification()
        notificationManager?.notify(Constants.NOTIFICATION_ID, notification)
    }

    private fun createNotification(): Notification {
        val track = currentTrack
        val isPlaying = isPlaying()

        val playPauseAction = if (isPlaying) {
            createAction(R.drawable.ic_pause, getString(R.string.pause), Constants.ACTION_PAUSE)
        } else {
            createAction(R.drawable.ic_play, getString(R.string.play), Constants.ACTION_PLAY)
        }

        val builder = NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle(track?.title ?: getString(R.string.app_name))
            .setContentText(track?.artist ?: "")
            .setSubText(track?.album ?: "")
            .setLargeIcon(loadArtworkSynchronous(track?.artworkUrl))
            .setOngoing(isPlaying)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(createAction(R.drawable.ic_skip_previous, getString(R.string.previous), Constants.ACTION_PREVIOUS))
            .addAction(playPauseAction)
            .addAction(createAction(R.drawable.ic_skip_next, getString(R.string.next), Constants.ACTION_NEXT))
            .setStyle(
                androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(exoPlayer!!)
                    .setShowActionsInCompactView(0, 1, 2)
                    .setMediaSession(mediaSession?.sessionToken)
            )

        // Add media session token for lock screen controls
        mediaSession?.sessionToken?.let { token ->
            builder.setMediaSession(token.getSessionToken2())
        }

        return builder.build()
    }

    private fun createAction(iconRes: Int, title: String, action: String): NotificationCompat.Action {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            setAction(action)
        }
        val pendingIntent = PendingIntent.getService(
            this, action.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action(iconRes, title, pendingIntent)
    }

        private fun loadArtwork(url: String?, callback: (Bitmap?) -> Unit) {
        if (url != null && url.isNotEmpty()) {
            // Use Coil to load bitmap asynchronously
            ImageLoader(this).load(url).bitmapCallback(object : BitmapCallback {
                override fun onBitmapReady(bitmap: Bitmap?) {
                    callback(bitmap)
                }
                override fun onError(exception: Exception) {
                    callback(null)
                }
            })
        } else {
            callback(BitmapFactory.decodeResource(resources, R.drawable.ic_music_note))
        }
    }

    @UnstableApi private fun loadArtworkSynchronous(url: String?): Bitmap {
        var result: Bitmap? = null
        val latch = java.util.concurrent.CountDownLatch(1)
        var completed = false

        if (url != null && url.isNotEmpty()) {
            ImageLoader(this).load(url).bitmapCallback(object : BitmapCallback {
                override fun onBitmapReady(bitmap: Bitmap?) {
                    result = bitmap
                    completed = true
                    latch.countDown()
                }
                override fun onError(exception: Exception) {
                    result = BitmapFactory.decodeResource(resources, R.drawable.ic_music_note)
                    completed = true
                    latch.countDown()
                }
            })
        } else {
            result = BitmapFactory.decodeResource(resources, R.drawable.ic_music_note)
            completed = true
        }

        if (!completed) {
            latch.wait(5000) // 5 second timeout
        }

        return result ?: BitmapFactory.decodeResource(resources, R.drawable.ic_music_note)
    }

    override fun onDestroy() {
        exoPlayer?.release()
        exoPlayer = null
        mediaSession?.release()
        mediaSession = null
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }
}