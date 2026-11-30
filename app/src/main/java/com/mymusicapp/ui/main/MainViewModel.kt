package com.mymusicapp.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.repository.MusicRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel(
    private val repository: MusicRepository
) : ViewModel() {

    // UI State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab

    // Listen Now data
    private val _listenNowTracks = MutableStateFlow<List<Track>>(emptyList())
    val listenNowTracks: StateFlow<List<Track>> = _listenNowTracks

    // Browse data
    private val _browseCategories = MutableStateFlow<List<BrowseCategory>>(emptyList())
    val browseCategories: StateFlow<List<BrowseCategory>> = _browseCategories

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        // Load listen now recommendations
        viewModelScope.launch {
            // In a real app, this would fetch personalized recommendations
            // For now, load some trending/popular tracks
            loadTrendingTracks()
        }

        // Load browse categories
        _browseCategories.value = getDefaultCategories()
    }

    private fun loadTrendingTracks() {
        _isSearching.value = true
        viewModelScope.launch {
            val result = repository.searchTracks("trending 2024", 20)
            _isSearching.value = false
            when (result) {
                is com.mymusicapp.data.repository.Result.Success -> {
                    _listenNowTracks.value = result.data
                }
                is com.mymusicapp.data.repository.Result.Failure -> {
                    _searchError.value = result.exception.message
                }
            }
        }
    }

    fun search(query: String) {
        if (query.trim().isEmpty()) {
            _searchResults.value = emptyList()
            return
        }

        _searchQuery.value = query
        _isSearching.value = true
        _searchError.value = null

        viewModelScope.launch {
            val result = repository.searchTracks(query)
            _isSearching.value = false
            when (result) {
                is com.mymusicapp.data.repository.Result.Success -> {
                    _searchResults.value = result.data
                }
                is com.mymusicapp.data.repository.Result.Failure -> {
                    _searchError.value = result.exception.message
                    _searchResults.value = emptyList()
                }
            }
        }
    }

    fun setSelectedTab(index: Int) {
        _selectedTab.value = index
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _searchError.value = null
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
            BrowseCategory("pop", "Pop", "Top hits and new releases", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "pop"),
            BrowseCategory("rock", "Rock", "Classic and modern rock", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "rock"),
            BrowseCategory("hiphop", "Hip Hop", "Rap and hip hop essentials", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "hip hop"),
            BrowseCategory("electronic", "Electronic", "EDM, house, and more", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "electronic"),
            BrowseCategory("indie", "Indie", "Independent artists", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "indie"),
            BrowseCategory("rnb", "R&B", "Soul and R&B classics", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "r&b"),
            BrowseCategory("country", "Country", "Country hits", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "country"),
            BrowseCategory("latin", "Latin", "Latin music worldwide", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg", "latin")
        )
    }
}