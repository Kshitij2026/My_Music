package com.mymusicapp.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.ui.components.BrowseCategorySection
import com.mymusicapp.ui.components.BrowseHeader
import com.mymusicapp.ui.components.CategoryCard
import com.mymusicapp.ui.player.PlayerViewModel

private val categoryAccentColors = listOf(
    Color(0xFFFA243C),
    Color(0xFF5E5CE6),
    Color(0xFFFF9F0A),
    Color(0xFF30D158),
    Color(0xFFBF5AF2),
    Color(0xFF0A84FF),
    Color(0xFFFF375F),
    Color(0xFF64D2FF)
)

@Composable
fun BrowseScreen(
    viewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    glassEnabled: Boolean = true,
    onAppearanceClick: () -> Unit = {},
    onCategorySelected: (String) -> Unit = {}
) {
    val categories by viewModel.browseCategories.collectAsStateWithLifecycle()
    val categoryTracks by viewModel.categoryTracks.collectAsStateWithLifecycle()
    val categoryPairs = remember(categories) { categories.chunked(2) }

    Column(modifier = Modifier.fillMaxSize()) {
        BrowseHeader(
            glassEnabled = glassEnabled,
            onAppearanceClick = onAppearanceClick
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "category_grid", contentType = "category_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    categoryPairs.forEachIndexed { rowIdx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEachIndexed { colIdx, category ->
                                val color = categoryAccentColors[(rowIdx * 2 + colIdx) % categoryAccentColors.size]
                                CategoryCard(
                                    title = category.title,
                                    subtitle = category.subtitle,
                                    accentColor = color,
                                    onClick = { onCategorySelected(category.query) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            items(
                items = categories,
                key = { it.id },
                contentType = { "browse_section" }
            ) { category ->
                LaunchedEffect(category.id) {
                    viewModel.loadCategoryTracks(category)
                }
                val tracks = categoryTracks[category.id].orEmpty()
                if (tracks.isNotEmpty()) {
                    BrowseCategorySection(
                        category = category,
                        tracks = tracks,
                        playerViewModel = playerViewModel,
                        onCategoryClick = { onCategorySelected(category.query) }
                    )
                }
            }
        }
    }
}
