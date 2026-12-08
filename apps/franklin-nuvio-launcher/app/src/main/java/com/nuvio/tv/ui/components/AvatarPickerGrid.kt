package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.jio.franklin.ui.components.FranklinAvatarButton
import com.jio.franklin.ui.components.FranklinChip
import com.nuvio.tv.R
import com.nuvio.tv.data.remote.supabase.AvatarCatalogItem

private val PinnedAvatarCategories = listOf("anime", "animation", "tv", "movie", "gaming")

/** Avatar cell of the picker (Paper `Profiles · Edit (avatar)`): 64dp, 4dp ring of focus fill. */
private val AvatarCellSize = 64.dp
private val AvatarColumnGap = 14.dp
private val AvatarRowGap = 12.dp
private val ChipGap = 8.dp

/**
 * The avatar catalog: a row of category chips over a grid of round avatars. The chosen avatar
 * carries a check; focus is the white ring of fill (FranklinAvatarButton). Both the chips and the
 * grid remember the last focused item, so moving between them and the rest of the editor comes
 * back to the same place. [entryFocusRequester] lands on the last focused avatar still shown,
 * else the chosen one, else the first.
 */
@Composable
fun AvatarPickerGrid(
    avatars: List<AvatarCatalogItem>,
    selectedAvatarId: String?,
    onAvatarSelected: (AvatarCatalogItem) -> Unit,
    modifier: Modifier = Modifier,
    onAvatarFocused: ((AvatarCatalogItem?) -> Unit)? = null,
    entryFocusRequester: FocusRequester? = null
) {
    val categories = remember(avatars) {
        buildList {
            add("all")
            if (avatars.any { it.memberOnly }) add("supporter")

            val normalizedCategories = avatars
                .filterNot { it.memberOnly }
                .mapNotNull { avatar -> avatar.category.trim().takeIf { it.isNotEmpty() } }
                .distinct()

            PinnedAvatarCategories.forEach { category ->
                if (normalizedCategories.any { it.equals(category, ignoreCase = true) }) {
                    add(category)
                }
            }

            normalizedCategories
                .filterNot { category ->
                    PinnedAvatarCategories.any { it.equals(category, ignoreCase = true) }
                }
                .sortedBy { it.lowercase() }
                .forEach(::add)
        }
    }
    var selectedCategory by rememberSaveable { mutableStateOf("all") }

    LaunchedEffect(categories) {
        if (selectedCategory !in categories) selectedCategory = "all"
    }

    val filteredAvatars = remember(avatars, selectedCategory) {
        when (selectedCategory) {
            "all" -> avatars
            "supporter" -> avatars.filter { it.memberOnly }
            else -> avatars.filter {
                !it.memberOnly && it.category.equals(selectedCategory, ignoreCase = true)
            }
        }
    }
    // Coming back into the grid lands where focus last was, else on the chosen avatar, else the first.
    var lastFocusedAvatarId by rememberSaveable { mutableStateOf<String?>(null) }
    val entryAvatarId = filteredAvatars.firstOrNull { it.id == lastFocusedAvatarId }?.id
        ?: filteredAvatars.firstOrNull { it.id == selectedAvatarId }?.id
        ?: filteredAvatars.firstOrNull()?.id

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(ChipGap)
        ) {
            items(categories, key = { it }) { category ->
                FranklinChip(
                    label = categoryLabel(category),
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.FixedSize(AvatarCellSize),
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(AvatarColumnGap),
            verticalArrangement = Arrangement.spacedBy(AvatarRowGap)
        ) {
            items(filteredAvatars, key = { it.id }) { avatar ->
                val isSelected = avatar.id == selectedAvatarId
                FranklinAvatarButton(
                    onClick = { onAvatarSelected(avatar) },
                    size = AvatarCellSize,
                    selected = isSelected,
                    modifier = Modifier
                        .then(
                            if (entryFocusRequester != null && avatar.id == entryAvatarId) {
                                Modifier.focusRequester(entryFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .onFocusChanged {
                            if (it.isFocused) {
                                lastFocusedAvatarId = avatar.id
                                onAvatarFocused?.invoke(avatar)
                            }
                        }
                        .semantics {
                            contentDescription = avatar.displayName
                            selected = isSelected
                        }
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(avatar.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

@Composable
private fun categoryLabel(category: String): String {
    return when (category.lowercase()) {
        "all" -> stringResource(R.string.profile_avatar_category_all)
        "supporter" -> stringResource(R.string.profile_avatar_category_supporter)
        "anime" -> stringResource(R.string.profile_avatar_category_anime)
        "animation" -> stringResource(R.string.profile_avatar_category_animation)
        "movie" -> stringResource(R.string.profile_avatar_category_movie)
        "tv" -> stringResource(R.string.profile_avatar_category_tv)
        "gaming" -> stringResource(R.string.profile_avatar_category_gaming)
        else -> category.replaceFirstChar { it.uppercase() }
    }
}
