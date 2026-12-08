package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.components.FranklinTileChip
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.data.remote.supabase.ProfileBackgroundCatalogItem

/** Columns of the background picker (Paper `Profiles · Edit (background)`). */
private const val BackgroundColumns = 3

/**
 * Profile backgrounds as 16:9 media tiles: the plain page ("Normal"), the custom image set on the
 * web (when there is one), then the catalog. The one in use carries a check chip; focus is the
 * media tile's own (2dp primary border). [entryFocusRequester] lands on the tile in use.
 */
@Composable
fun ProfileBackgroundPicker(
    backgrounds: List<ProfileBackgroundCatalogItem>,
    selectedBackgroundId: String?,
    customBackgroundUrl: String?,
    selectedBackgroundUrl: String?,
    onStandardBackgroundSelected: () -> Unit,
    onBackgroundSelected: (ProfileBackgroundCatalogItem) -> Unit,
    onCustomBackgroundSelected: () -> Unit,
    modifier: Modifier = Modifier,
    entryFocusRequester: FocusRequester? = null
) {
    val customUrl = customBackgroundUrl?.takeIf { it.isNotBlank() }
    val standardSelected = selectedBackgroundId == null && selectedBackgroundUrl == null
    val customSelected = customUrl != null && selectedBackgroundId == null && customUrl == selectedBackgroundUrl
    val selectedCatalogId = selectedBackgroundId.takeIf { selectedBackgroundUrl == null }
    val entryKey = when {
        customSelected -> "custom"
        selectedCatalogId != null && backgrounds.any { it.id == selectedCatalogId } -> "catalog:$selectedCatalogId"
        else -> "standard"
    }
    fun Modifier.entry(key: String) =
        if (entryFocusRequester != null && key == entryKey) focusRequester(entryFocusRequester) else this

    LazyVerticalGrid(
        columns = GridCells.Fixed(BackgroundColumns),
        modifier = modifier
            .fillMaxWidth()
            .focusRestorer(),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
    ) {
        item(key = "standard") {
            BackgroundTile(
                label = stringResource(R.string.profile_background_normal),
                selected = standardSelected,
                onClick = onStandardBackgroundSelected,
                modifier = Modifier.entry("standard")
            ) {
                Box(modifier = Modifier.fillMaxSize().background(FranklinTheme.colors.surface))
            }
        }
        if (customUrl != null) {
            item(key = "custom") {
                BackgroundTile(
                    label = stringResource(R.string.profile_background_custom),
                    selected = customSelected,
                    onClick = onCustomBackgroundSelected,
                    modifier = Modifier.entry("custom")
                ) {
                    CustomProfileBackgroundImage(
                        imageUrl = customUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        backgrounds.forEach { background ->
            item(key = "catalog:${background.id}") {
                BackgroundTile(
                    label = background.displayName,
                    selected = background.id == selectedCatalogId,
                    onClick = { onBackgroundSelected(background) },
                    modifier = Modifier.entry("catalog:${background.id}")
                ) {
                    ProfileBackgroundImage(
                        background = background,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun BackgroundTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    image: @Composable BoxScope.() -> Unit
) {
    FranklinPosterCard(
        title = label,
        onClick = onClick,
        aspectRatio = FranklinPosterAspect.Landscape,
        modifier = modifier.semantics { this.selected = selected },
        badge = if (selected) {
            { FranklinTileChip(text = stringResource(R.string.cd_selected), icon = FranklinIcons.Check) }
        } else {
            null
        },
        image = image
    )
}

@Composable
fun ProfileBackgroundImage(
    background: ProfileBackgroundCatalogItem,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(background.imageFile)
            .memoryCacheKey("profile-background-${background.id}-v${background.assetVersion}")
            .diskCachePolicy(CachePolicy.DISABLED)
            .allowRgb565(false)
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}

@Composable
fun CustomProfileBackgroundImage(
    imageUrl: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(imageUrl)
            .memoryCacheKey("custom-profile-background-$imageUrl")
            .diskCacheKey("custom-profile-background-$imageUrl")
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowRgb565(false)
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}
