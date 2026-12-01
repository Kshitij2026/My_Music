package com.mymusicapp.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mymusicapp.data.model.LyricLine
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.repository.MusicRepository
import com.mymusicapp.data.repository.Result
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val repository: MusicRepository
) : ViewModel() {

    private var playbackService: MediaPlaybackService? = null

    private val _playbackState = MutableStateFlow(MediaPlaybackService.PlaybackState.IDLE)
    val playbackState: StateFlow<MediaPlaybackService.PlaybackState> = _playbackState

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue

    private val _currentQueueIndex = MutableStateFlow(0)
    val currentQueueIndex: StateFlow<Int> = _currentQueueIndex

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition

    private val _totalDuration = MutableStateFlow(0L)
    val totalDuration: StateFlow<Long> = _totalDuration

    private val _shuffleMode = MutableStateFlow(false)
    val shuffleMode: StateFlow<Boolean> = _shuffleMode

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode

    private val _lyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyrics: StateFlow<List<LyricLine>> = _lyrics

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics

    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    private val _videoModeEnabled = MutableStateFlow(false)
    val videoModeEnabled: StateFlow<Boolean> = _videoModeEnabled

    private val _hasVideoStream = MutableStateFlow(false)
    val hasVideoStream: StateFlow<Boolean> = _hasVideoStream

    val playlists: StateFlow<List<PlaylistEntity>> = repository.getAllPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var pendingPlayRequest: PendingPlayRequest? = null

    private data class PendingPlayRequest(
        val track: Track,
        val queue: List<Track>,
        val index: Int,
        val searchContext: String?
    )

    init {
        viewModelScope.launch {
            while (true) {
                val isPlayingNow = _playbackState.value == MediaPlaybackService.PlaybackState.PLAYING
                if (isPlayingNow || _totalDuration.value <= 0L) {
                    playbackService?.let { service ->
                        val pos = service.getCurrentPosition()
                        val dur = service.getDuration()
                        if (pos != _currentPosition.value) _currentPosition.value = pos
                        if (dur != _totalDuration.value) _totalDuration.value = dur
                    }
                }
                delay(if (isPlayingNow) 200L else 500L)
            }
        }
    }

    fun attachService(service: MediaPlaybackService) {
        playbackService = service

        service.setPlaybackStateListener { state ->
            _playbackState.value = state
        }

        service.setCurrentTrackListener { track ->
            val previousId = _currentTrack.value?.id
            _currentTrack.value = track
            if (track != null && track.id != previousId) {
                loadLyrics(track)
            }
        }

        service.setQueueListener { queue, index ->
            _queue.value = queue
            _currentQueueIndex.value = index
        }

        service.setErrorListener { message ->
            _errorMessage.value = message
        }

        service.setVideoAvailableListener { available ->
            _hasVideoStream.value = available
        }

        _shuffleMode.value = service.getShuffleMode()
        _repeatMode.value = service.getRepeatMode()
        service.setVolume(_volume.value)
        service.setVideoModeEnabled(_videoModeEnabled.value)

        pendingPlayRequest?.let { req ->
            pendingPlayRequest = null
            service.playTrack(req.track, req.queue, req.index, req.searchContext)
        }
    }

    fun detachService() {
        playbackService = null
    }

    fun playPause() {
        playbackService?.playPause()
    }

    fun playNext() {
        playbackService?.playNext()
    }

    fun playPrevious() {
        playbackService?.playPrevious()
    }

    fun seekTo(position: Long) {
        _currentPosition.value = position
        playbackService?.seekTo(position)
    }

    fun setShuffleMode(enabled: Boolean) {
        _shuffleMode.value = enabled
        playbackService?.setShuffleMode(enabled)
    }

    fun setRepeatMode(mode: Int) {
        _repeatMode.value = mode
        playbackService?.setRepeatMode(mode)
    }

    fun toggleShuffle() {
        setShuffleMode(!_shuffleMode.value)
    }

    fun toggleRepeat() {
        val modes = listOf(
            Player.REPEAT_MODE_OFF,
            Player.REPEAT_MODE_ALL,
            Player.REPEAT_MODE_ONE
        )
        val currentIndex = modes.indexOf(_repeatMode.value)
        val nextIndex = (currentIndex + 1) % modes.size
        setRepeatMode(modes[nextIndex])
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _volume.value = clamped
        playbackService?.setVolume(clamped)
    }

    fun setVideoModeEnabled(enabled: Boolean) {
        _videoModeEnabled.value = enabled
        playbackService?.setVideoModeEnabled(enabled)
    }

    fun getExoPlayer(): ExoPlayer? = playbackService?.getExoPlayer()

    fun addToQueue(track: Track) {
        playbackService?.addToQueue(track)
    }

    fun removeFromQueue(index: Int) {
        playbackService?.removeFromQueue(index)
    }

    fun clearQueue() {
        playbackService?.clearQueue()
    }

    fun playTrack(
        track: Track,
        queue: List<Track> = emptyList(),
        index: Int = 0,
        searchContext: String? = null
    ) {
        val service = playbackService
        if (service != null) {
            service.playTrack(track, queue, index, searchContext)
        } else {
            pendingPlayRequest = PendingPlayRequest(track, queue, index, searchContext)
            _currentTrack.value = track
            _queue.value = if (queue.isNotEmpty()) queue else listOf(track)
            _currentQueueIndex.value = index
            loadLyrics(track)
        }
    }

    fun isFavorite(trackId: String): Flow<Boolean> {
        return if (trackId.isBlank()) flowOf(false) else repository.isFavorite(trackId)
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            repository.toggleFavorite(track)
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch {
            repository.startDownload(track)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track)
        }
    }

    fun createPlaylistWithTrack(name: String, track: Track) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val res = repository.createPlaylist(trimmed, "", track.artworkUrl)
            if (res is Result.Success) {
                repository.addTrackToPlaylist(res.value, track)
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun loadLyrics(track: Track) {
        _isLoadingLyrics.value = true
        _lyrics.value = emptyList()

        viewModelScope.launch {
            val result = repository.getLyrics(track)
            _isLoadingLyrics.value = false
            _lyrics.value = when (result) {
                is Result.Success -> result.value
                is Result.Failure -> emptyList()
            }
        }
    }

    fun getProgress(): Float {
        return if (_totalDuration.value > 0) {
            (_currentPosition.value.toFloat() / _totalDuration.value.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    fun getFormattedCurrentPosition(): String = formatTime(_currentPosition.value)
    fun getFormattedDuration(): String = formatTime(_totalDuration.value)

    private fun formatTime(millis: Long): String {
        val safeMillis = millis.coerceAtLeast(0L)
        val seconds = (safeMillis / 1000).toInt()
        val minutes = seconds / 60
        val secs = seconds % 60
        return String.format(java.util.Locale.US, "%d:%02d", minutes, secs)
    }
}

class PlayerViewModelFactory(
    private val repository: MusicRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlayerViewModel::class.java)) {
            return PlayerViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
