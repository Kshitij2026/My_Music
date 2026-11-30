package com.mymusicapp.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.repository.MusicRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val repository: MusicRepository,
    private val playbackService: MediaPlaybackService
) : ViewModel() {

    // Current playback state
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

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration

    private val _shuffleMode = MutableStateFlow(false)
    val shuffleMode: StateFlow<Boolean> = _shuffleMode

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode

    private val _lyrics = MutableStateFlow<String?>(null)
    val lyrics: StateFlow<String?> = _lyrics

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics

    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume

    init {
        observePlayback()
    }

    private fun observePlayback() {
        playbackService.setPlaybackStateListener { state ->
            _playbackState.value = state
        }

        playbackService.setCurrentTrackListener { track ->
            _currentTrack.value = track
            track?.let { loadLyrics(it) }
        }

        playbackService.setQueueListener { queue, index ->
            _queue.value = queue
            _currentQueueIndex.value = index
        }

        // Update position periodically
        viewModelScope.launch {
            while (true) {
                _currentPosition.value = playbackService.getCurrentPosition()
                _duration.value = playbackService.getDuration()
                kotlinx.coroutines.delay(500)
            }
        }

        _shuffleMode.value = playbackService.getShuffleMode()
        _repeatMode.value = playbackService.getRepeatMode()
    }

    fun playPause() {
        playbackService.playPause()
    }

    fun playNext() {
        playbackService.playNext()
    }

    fun playPrevious() {
        playbackService.playPrevious()
    }

    fun seekTo(position: Long) {
        playbackService.seekTo(position)
    }

    fun setShuffleMode(enabled: Boolean) {
        playbackService.setShuffleMode(enabled)
        _shuffleMode.value = enabled
    }

    fun setRepeatMode(mode: Int) {
        playbackService.setRepeatMode(mode)
        _repeatMode.value = mode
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
        _volume.value = volume.coerceIn(0f, 1f)
        playbackService.exoPlayer?.volume = _volume.value
    }

    fun addToQueue(track: Track) {
        playbackService.addToQueue(track)
    }

    fun removeFromQueue(index: Int) {
        playbackService.removeFromQueue(index)
    }

    fun clearQueue() {
        playbackService.clearQueue()
    }

    fun playTrack(track: Track, queue: List<Track> = emptyList(), index: Int = 0) {
        playbackService.playTrack(track, queue, index)
    }

    private fun loadLyrics(track: Track) {
        _isLoadingLyrics.value = true
        _lyrics.value = null

        viewModelScope.launch {
            val result = repository.getLyrics(track)
            _isLoadingLyrics.value = false
            when (result) {
                is com.mymusicapp.data.repository.Result.Success -> {
                    _lyrics.value = result.data
                }
                is com.mymusicapp.data.repository.Result.Failure -> {
                    _lyrics.value = null
                }
            }
        }
    }

    fun getProgress(): Float {
        return if (_duration.value > 0) {
            _currentPosition.value.toFloat() / _duration.value.toFloat()
        } else 0f
    }

    fun getFormattedCurrentPosition(): String {
        return formatTime(_currentPosition.value)
    }

    fun getFormattedDuration(): String {
        return formatTime(_duration.value)
    }

    fun getFormattedRemaining(): String {
        val remaining = _duration.value - _currentPosition.value
        return "-${formatTime(remaining)}"
    }

    private fun formatTime(millis: Long): String {
        val seconds = (millis / 1000).toInt()
        val minutes = seconds / 60
        val secs = seconds % 60
        return String.format("%d:%02d", minutes, secs)
    }

    override fun onCleared() {
        super.onCleared()
    }
}