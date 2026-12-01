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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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

    private val _videoModeEnabled = MutableStateFlow(
        prefs.getBoolean(Constants.PREF_VIDEO_MODE, false)
    )
    val videoModeEnabled: StateFlow<Boolean> = _videoModeEnabled

    private var liveSearchJob: Job? = null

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

    private val _recentSearches = MutableStateFlow(loadSavedRecentSearches())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    val availableGenres: List<GenreOption> = getAvailableGenreOptions()

    private val _selectedGenres = MutableStateFlow(loadSavedSelectedGenres())
    val selectedGenres: StateFlow<List<String>> = _selectedGenres

    private val _genreHomeTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val genreHomeTracks: StateFlow<Map<String, List<Track>>> = _genreHomeTracks

    private val _searchBasedHomeQuery = MutableStateFlow("")
    val searchBasedHomeQuery: StateFlow<String> = _searchBasedHomeQuery

    private val _searchBasedHomeTracks = MutableStateFlow<List<Track>>(emptyList())
    val searchBasedHomeTracks: StateFlow<List<Track>> = _searchBasedHomeTracks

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

    val recentlyPlayed: StateFlow<List<Track>> = repository.getRecentlyPlayedTracks(50)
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

    fun setVideoModeEnabled(enabled: Boolean) {
        _videoModeEnabled.value = enabled
        prefs.edit().putBoolean(Constants.PREF_VIDEO_MODE, enabled).apply()
    }

    private fun loadInitialData() {
        _browseCategories.value = getDefaultCategories()
        loadTrendingTracks()
        loadBrowseCategoryPreviews()
        loadPersonalizedHomeFeeds()
    }

    fun refreshHome() {
        loadTrendingTracks()
        loadPersonalizedHomeFeeds()
    }

    fun toggleGenre(genreId: String) {
        val current = _selectedGenres.value.toMutableList()
        if (current.contains(genreId)) {
            if (current.size > 1) {
                current.remove(genreId)
            }
        } else {
            current.add(genreId)
        }
        _selectedGenres.value = current
        prefs.edit().putString(Constants.PREF_SELECTED_GENRES, current.joinToString(",")).apply()

        val added = availableGenres.firstOrNull { it.id == genreId && current.contains(genreId) }
        if (added != null && !_genreHomeTracks.value.containsKey(added.id)) {
            viewModelScope.launch {
                val res = repository.searchTracks(added.query, 15)
                if (res is Result.Success && res.value.isNotEmpty()) {
                    _genreHomeTracks.value = _genreHomeTracks.value + (added.id to res.value)
                }
            }
        }
    }

    private fun loadPersonalizedHomeFeeds() {
        val chosenGenres = _selectedGenres.value
            .mapNotNull { id -> availableGenres.firstOrNull { it.id == id } }
        viewModelScope.launch {
            chosenGenres.forEach { genre ->
                launch {
                    val res = repository.searchTracks(genre.query, 15)
                    if (res is Result.Success && res.value.isNotEmpty()) {
                        _genreHomeTracks.value = _genreHomeTracks.value + (genre.id to res.value)
                    }
                }
            }
            val latestSearch = _recentSearches.value.firstOrNull()?.takeIf { it.isNotBlank() }
            if (latestSearch != null) {
                loadSearchBasedHomeFeed(latestSearch)
            }
        }
    }

    private suspend fun loadSearchBasedHomeFeed(query: String) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank() || SpotifyEmbedHelper.isSpotifyUrl(cleanQuery)) return
        val searchRes = repository.searchTracks(cleanQuery, 10)
        if (searchRes is Result.Success && searchRes.value.isNotEmpty()) {
            val seed = searchRes.value.first()
            val related = repository.getRelatedTracks(seed, 10, cleanQuery)
            val combined = (searchRes.value.take(6) + related)
                .distinctBy { "${com.mymusicapp.data.repository.normalizeForMatch(it.title)}|${com.mymusicapp.data.repository.normalizeForMatch(it.artist)}" }
                .take(15)
            if (combined.isNotEmpty()) {
                _searchBasedHomeQuery.value = cleanQuery
                _searchBasedHomeTracks.value = combined
            }
        }
    }

    private fun loadSavedSelectedGenres(): List<String> {
        val raw = prefs.getString(Constants.PREF_SELECTED_GENRES, null)
        if (raw.isNullOrBlank()) return listOf("bollywood", "pop")
        val validIds = getAvailableGenreOptions().map { it.id }.toSet()
        return raw.split(",").map { it.trim() }.filter { it in validIds }.ifEmpty { listOf("bollywood", "pop") }
    }

    private fun loadSavedRecentSearches(): List<String> {
        val raw = prefs.getString(Constants.PREF_RECENT_SEARCHES, null)
        if (raw == null) return listOf("Blinding Lights", "The Weeknd", "Arijit Singh", "Dua Lipa")
        return raw.split("|").map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun saveRecentSearches(searches: List<String>) {
        prefs.edit().putString(Constants.PREF_RECENT_SEARCHES, searches.joinToString("|")).apply()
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
        liveSearchJob?.cancel()
        executeSearch(query = query, recordRecent = true)
    }

    private fun executeSearch(query: String, recordRecent: Boolean) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            _isSearching.value = false
            return
        }

        if (recordRecent) {
            _searchQuery.value = query
        }
        _selectedSourceFilter.value = null
        _isSearching.value = true
        _searchError.value = null
        if (recordRecent && !SpotifyEmbedHelper.isSpotifyUrl(trimmed)) {
            val updated = (listOf(trimmed) + _recentSearches.value.filterNot {
                it.equals(trimmed, ignoreCase = true)
            }).take(10)
            _recentSearches.value = updated
            saveRecentSearches(updated)
        }

        liveSearchJob = viewModelScope.launch {
            val result = repository.searchTracks(trimmed)
            _isSearching.value = false
            when (result) {
                is Result.Success -> {
                    _searchResults.value = result.value
                    repository.prefetchTracks(result.value.take(3))
                    if (recordRecent && !SpotifyEmbedHelper.isSpotifyUrl(trimmed) && result.value.isNotEmpty()) {
                        launch { loadSearchBasedHomeFeed(trimmed) }
                    }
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
        liveSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            _selectedSourceFilter.value = null
            _isSearching.value = false
            return
        }
        if (SpotifyEmbedHelper.isSpotifyUrl(trimmed)) {
            executeSearch(trimmed, recordRecent = true)
            return
        }
        if (trimmed.length >= 2) {
            liveSearchJob = viewModelScope.launch {
                delay(320L)
                executeSearch(trimmed, recordRecent = false)
            }
        }
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        saveRecentSearches(emptyList())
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

    fun getPlaylistTracks(playlistId: Long) = repository.getPlaylistTracks(playlistId)

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track)
        }
    }

    fun createPlaylistWithTrack(name: String, track: Track) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val result = repository.createPlaylist(trimmed, "", track.artworkUrl)
            if (result is Result.Success) {
                repository.addTrackToPlaylist(result.value, track)
            }
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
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

    data class GenreOption(
        val id: String,
        val label: String,
        val query: String
    )

    private fun getAvailableGenreOptions(): List<GenreOption> {
        return listOf(
            GenreOption("english", "English", "english top hits 2025"),
            GenreOption("bollywood", "Bollywood / Hindi", "hindi bollywood hits 2025"),
            GenreOption("punjabi", "Punjabi", "punjabi hits 2025"),
            GenreOption("pop", "Pop", "pop top hits 2025"),
            GenreOption("hiphop", "Hip-Hop / Rap", "hip hop rap hits"),
            GenreOption("lofi", "Lo-Fi / Chill", "lofi chill beats"),
            GenreOption("phonk", "Phonk", "phonk drift bass music"),
            GenreOption("rnb", "R&B & Soul", "rnb soul hits"),
            GenreOption("rock", "Rock", "rock hits classics"),
            GenreOption("electronic", "Electronic / EDM", "edm house electronic hits"),
            GenreOption("indie", "Indie", "indie chill hits"),
            GenreOption("tamil", "Tamil", "tamil superhits"),
            GenreOption("telugu", "Telugu", "telugu top songs"),
            GenreOption("malayalam", "Malayalam", "malayalam hit songs"),
            GenreOption("kannada", "Kannada", "kannada hit songs"),
            GenreOption("marathi", "Marathi", "marathi hit songs"),
            GenreOption("bengali", "Bengali", "bengali hit songs"),
            GenreOption("gujarati", "Gujarati", "gujarati hit songs"),
            GenreOption("bhojpuri", "Bhojpuri", "bhojpuri hit songs"),
            GenreOption("haryanvi", "Haryanvi", "haryanvi hit songs"),
            GenreOption("urdu", "Urdu / Sufi", "urdu sufi ghazal songs"),
            GenreOption("kpop", "K-Pop", "kpop hits"),
            GenreOption("jpop", "J-Pop / Anime", "jpop anime hits"),
            GenreOption("spanish", "Spanish / Latin", "latin spanish hits"),
            GenreOption("jazz", "Jazz", "jazz essentials"),
            GenreOption("classical", "Classical", "classical instrumental"),
            GenreOption("country", "Country", "country hits"),
            GenreOption("metal", "Metal", "heavy metal rock"),
            GenreOption("acoustic", "Acoustic", "acoustic unplugged songs"),
            GenreOption("sad", "Sad / Heartbreak", "sad emotional songs"),
            GenreOption("workout", "Workout / Gym", "workout gym motivation music"),
            GenreOption("retro", "90s Classics", "90s classic hits")
        )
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
