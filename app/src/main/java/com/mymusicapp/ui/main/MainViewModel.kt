package com.mymusicapp.ui.main

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mymusicapp.MyMusicApplication
import com.mymusicapp.data.Constants
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackSource
import com.mymusicapp.data.repository.MusicRepository
import com.mymusicapp.data.repository.Result
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    application: Application,
    private val repository: MusicRepository
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("nothing_music_prefs", Context.MODE_PRIVATE)

    private val _glassEffectEnabled = MutableStateFlow(
        prefs.getBoolean(Constants.PREF_GLASS_EFFECT, true)
    )
    val glassEffectEnabled: StateFlow<Boolean> = _glassEffectEnabled

    private val _ambientModeEnabled = MutableStateFlow(
        prefs.getBoolean(Constants.PREF_AMBIENT_MODE, true)
    )
    val ambientModeEnabled: StateFlow<Boolean> = _ambientModeEnabled

    private val _darkThemeEnabled = MutableStateFlow(
        prefs.getBoolean(Constants.PREF_THEME_MODE, true)
    )
    val darkThemeEnabled: StateFlow<Boolean> = _darkThemeEnabled

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults

    private val _selectedSourceFilter = MutableStateFlow<TrackSource?>(null)
    val selectedSourceFilter: StateFlow<TrackSource?> = _selectedSourceFilter

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError

    private val _recentSearches = MutableStateFlow(
        listOf("Blinding Lights", "The Weeknd", "Arijit Singh", "Dua Lipa")
    )
    val recentSearches: StateFlow<List<String>> = _recentSearches

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab

    private val _listenNowTracks = MutableStateFlow<List<Track>>(emptyList())
    val listenNowTracks: StateFlow<List<Track>> = _listenNowTracks

    private val _spotifyTopCharts = MutableStateFlow<List<Track>>(emptyList())
    val spotifyTopCharts: StateFlow<List<Track>> = _spotifyTopCharts

    private val _youtubeTrending = MutableStateFlow<List<Track>>(emptyList())
    val youtubeTrending: StateFlow<List<Track>> = _youtubeTrending

    private val _newReleases = MutableStateFlow<List<Track>>(emptyList())
    val newReleases: StateFlow<List<Track>> = _newReleases

    private val _isLoadingHome = MutableStateFlow(false)
    val isLoadingHome: StateFlow<Boolean> = _isLoadingHome

    private val _browseCategories = MutableStateFlow<List<BrowseCategory>>(emptyList())
    val browseCategories: StateFlow<List<BrowseCategory>> = _browseCategories

    private val _categoryTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val categoryTracks: StateFlow<Map<String, List<Track>>> = _categoryTracks

    val downloadedTracks: StateFlow<List<Track>> = repository.getDownloadedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = repository.getAllPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteTracks: StateFlow<List<Track>> = repository.getFavoriteTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<Track>> = repository.getRecentlyPlayedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        loadInitialData()
    }

    fun setGlassEffectEnabled(enabled: Boolean) {
        _glassEffectEnabled.value = enabled
        prefs.edit().putBoolean(Constants.PREF_GLASS_EFFECT, enabled).apply()
    }

    fun setAmbientModeEnabled(enabled: Boolean) {
        _ambientModeEnabled.value = enabled
        prefs.edit().putBoolean(Constants.PREF_AMBIENT_MODE, enabled).apply()
    }

    fun setDarkThemeEnabled(enabled: Boolean) {
        _darkThemeEnabled.value = enabled
        prefs.edit().putBoolean(Constants.PREF_THEME_MODE, enabled).apply()
    }

    private fun loadInitialData() {
        _browseCategories.value = getDefaultCategories()
        loadTrendingTracks()
        loadBrowseCategoryPreviews()
    }

    fun refreshHome() {
        loadTrendingTracks()
    }

    private fun loadTrendingTracks() {
        _isLoadingHome.value = true
        viewModelScope.launch {
            val trendingDeferred = async { repository.getTrendingTracks(20) }
            val spotifyDeferred = async { repository.getSpotifyTopCharts(20) }
            val youtubeDeferred = async { repository.getYouTubeTrending(15) }
            val newReleasesDeferred = async { repository.searchTracks("new hits 2025", 15) }

            val trendingResult = trendingDeferred.await()
            val spotifyResult = spotifyDeferred.await()
            val youtubeResult = youtubeDeferred.await()
            val newReleasesResult = newReleasesDeferred.await()
            _isLoadingHome.value = false

            if (trendingResult is Result.Success) {
                _listenNowTracks.value = trendingResult.value
                repository.prefetchTracks(trendingResult.value.take(2))
            }
            if (spotifyResult is Result.Success) {
                _spotifyTopCharts.value = spotifyResult.value
                repository.prefetchTracks(spotifyResult.value.take(3))
            }
            if (youtubeResult is Result.Success) {
                _youtubeTrending.value = youtubeResult.value
            }
            if (newReleasesResult is Result.Success) {
                _newReleases.value = newReleasesResult.value
            }
        }
    }

    private fun loadBrowseCategoryPreviews() {
        viewModelScope.launch {
            _browseCategories.value.take(4).forEach { category ->
                launch {
                    val result = repository.searchTracks(category.query, 10)
                    if (result is Result.Success && result.value.isNotEmpty()) {
                        _categoryTracks.value = _categoryTracks.value + (category.id to result.value)
                    }
                }
            }
        }
    }

    fun loadCategoryTracks(category: BrowseCategory) {
        if (_categoryTracks.value.containsKey(category.id)) return
        viewModelScope.launch {
            val result = repository.searchTracks(category.query, 15)
            if (result is Result.Success) {
                _categoryTracks.value = _categoryTracks.value + (category.id to result.value)
            }
        }
    }

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            return
        }

        _searchQuery.value = query
        _selectedSourceFilter.value = null
        _isSearching.value = true
        _searchError.value = null
        if (!SpotifyEmbedHelper.isSpotifyUrl(trimmed)) {
            _recentSearches.value = (listOf(trimmed) + _recentSearches.value.filterNot {
                it.equals(trimmed, ignoreCase = true)
            }).take(10)
        }

        viewModelScope.launch {
            val result = repository.searchTracks(trimmed)
            _isSearching.value = false
            when (result) {
                is Result.Success -> {
                    _searchResults.value = result.value
                    repository.prefetchTracks(result.value.take(3))
                }
                is Result.Failure -> {
                    _searchError.value = result.exception.message ?: "Search failed"
                    _searchResults.value = emptyList()
                }
            }
        }
    }

    fun setSourceFilter(source: TrackSource?) {
        _selectedSourceFilter.value = source
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            _selectedSourceFilter.value = null
        }
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
    }

    fun setSelectedTab(index: Int) {
        _selectedTab.value = index
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _searchError.value = null
        _selectedSourceFilter.value = null
    }

    fun createPlaylist(name: String, description: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createPlaylist(name.trim(), description.trim(), "")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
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

    data class BrowseCategory(
        val id: String,
        val title: String,
        val subtitle: String,
        val artworkUrl: String,
        val query: String
    )

    private fun getDefaultCategories(): List<BrowseCategory> {
        return listOf(
            BrowseCategory("spotify_top", "Spotify Top 50", "Global chart hits", "", "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_GLOBAL_TOP_50}"),
            BrowseCategory("spotify_viral", "Spotify Viral 50", "Trending worldwide", "", "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_VIRAL_50}"),
            BrowseCategory("pop", "Pop", "Top hits and new releases", "", "pop hits"),
            BrowseCategory("hiphop", "Hip-Hop", "Rap and hip-hop essentials", "", "hip hop"),
            BrowseCategory("bollywood", "Bollywood", "Hindi hits and melodies", "", "arijit singh hindi"),
            BrowseCategory("electronic", "Electronic", "EDM, house, and chill", "", "electronic dance"),
            BrowseCategory("rock", "Rock", "Classic and modern rock", "", "rock anthems"),
            BrowseCategory("rnb", "R&B & Soul", "Soul and R&B classics", "", "r&b soul")
        )
    }
}

class MainViewModelFactory(
    private val application: MyMusicApplication,
    private val repository: MusicRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(application, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
