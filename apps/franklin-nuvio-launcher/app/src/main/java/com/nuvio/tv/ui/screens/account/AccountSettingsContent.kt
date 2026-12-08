@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.util.firstGraphemeOrNull
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsNote
import com.nuvio.tv.ui.screens.settings.settingsRowShape
import com.nuvio.tv.ui.util.contentTextDirection
import kotlinx.coroutines.launch

/**
 * Settings › Account › Account (Paper "Account › Account"): the sync account and what it holds.
 * Signed in: the account, Watch stats and Sign out in one group, then the synced data per profile.
 * Signed out: sign in and Watch stats.
 */
@Composable
fun AccountSettingsContent(
    uiState: AccountUiState,
    viewModel: AccountViewModel,
    onNavigateToAuthQrSignIn: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null
) {
    val statsFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var showWatchStats by remember { mutableStateOf(false) }
    var showSignOutConfirmation by remember { mutableStateOf(false) }
    val firstRowModifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = com.nuvio.tv.ui.screens.settings.SettingsListBottomPadding),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        when (val authState = uiState.authState) {
            is AuthState.Loading -> Text(
                text = stringResource(R.string.account_loading),
                style = FranklinTheme.typography.body,
                color = FranklinTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            is AuthState.SignedOut -> SettingsGroupCard(
                title = stringResource(R.string.settings_account_sync_group),
                subtitle = stringResource(R.string.account_sync_description)
            ) {
                SettingsActionRow(
                    title = stringResource(
                        if (viewModel.usesEmailPasswordLogin) R.string.account_signin_email_title else R.string.account_signin_qr_title
                    ),
                    subtitle = stringResource(
                        if (viewModel.usesEmailPasswordLogin) R.string.account_signin_email_subtitle else R.string.account_signin_qr_subtitle
                    ),
                    leadingIcon = Icons.Rounded.VpnKey,
                    onClick = onNavigateToAuthQrSignIn,
                    modifier = firstRowModifier
                )
                WatchStatsRow(statsFocus) { showWatchStats = true }
            }

            is AuthState.FullAccount -> {
                SettingsGroupCard(title = stringResource(R.string.settings_account_sync_group)) {
                    AccountStatusRow(email = authState.email)
                    WatchStatsRow(statsFocus, modifier = firstRowModifier) { showWatchStats = true }
                    SignOutRow(onClick = { showSignOutConfirmation = true })
                }
                val overview = uiState.syncOverview
                if (overview != null) {
                    SyncedDataSection(overview)
                } else if (uiState.isSyncOverviewLoading) {
                    SettingsNote(text = stringResource(R.string.account_loading_sync))
                }
            }
        }
        SettingsNote(text = stringResource(R.string.account_sync_restart_note))
    }

    if (showWatchStats) {
        WatchStatsDialog(onDismiss = {
            showWatchStats = false
            scope.launch { statsFocus.requestFocusAfterFrames() }
        })
    }
    if (showSignOutConfirmation) {
        AccountSignOutConfirmationDialog(
            onConfirm = {
                viewModel.signOut()
                showSignOutConfirmation = false
            },
            onDismiss = { showSignOutConfirmation = false }
        )
    }
}

@Composable
private fun WatchStatsRow(focus: FocusRequester, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SettingsActionRow(
        title = stringResource(R.string.watch_stats_title),
        subtitle = stringResource(R.string.watch_stats_entry_detail),
        leadingIcon = Icons.Rounded.BarChart,
        onClick = onClick,
        modifier = modifier.focusRequester(focus)
    )
}

/** The signed-in account: not a control, so it takes no focus. */
@Composable
private fun AccountStatusRow(email: String) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(settingsRowShape())
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Person,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = email,
                style = FranklinTheme.typography.rowTitle,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.account_sync_description),
                style = FranklinTheme.typography.body,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        FranklinStatusPill(
            text = stringResource(R.string.account_signed_in_label),
            dotColor = colors.success,
            contentColor = colors.success,
            containerColor = colors.successSurface,
            monospace = false
        )
    }
}

/** Sign out: a destructive row, red at rest, Franklin's white fill on focus. */
@Composable
private fun SignOutRow(onClick: () -> Unit) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) colors.onPrimary else colors.error
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics { role = Role.Button },
        shape = ClickableSurfaceDefaults.shape(settingsRowShape()),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            focusedContainerColor = colors.primary,
            pressedContainerColor = colors.primary
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.account_sign_out),
                style = FranklinTheme.typography.rowTitle,
                color = content,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** What each profile has synced: a table with a header row and one row per profile. */
@Composable
private fun SyncedDataSection(overview: SyncOverview) {
    val colors = FranklinTheme.colors
    FranklinSection(title = "") {
        // Same heading as every other settings group.
        com.nuvio.tv.ui.screens.settings.SettingsHeading(
            title = stringResource(R.string.settings_account_synced_data),
            group = true,
            trailing = pluralStringResource(
                R.plurals.settings_account_profiles_count,
                overview.perProfile.size,
                overview.perProfile.size
            ).uppercase()
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FranklinShapes.CardRadius)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SyncTableRow(
                modifier = Modifier.background(colors.surfaceContainerLow),
                name = {
                    Text(
                        text = stringResource(R.string.settings_account_column_profile),
                        style = FranklinTheme.typography.caption,
                        color = colors.onSurfaceVariant
                    )
                },
                values = listOf(
                    stringResource(R.string.settings_account_column_addons),
                    stringResource(R.string.settings_account_column_plugins),
                    stringResource(R.string.settings_account_column_library),
                    stringResource(R.string.settings_account_column_progress),
                    stringResource(R.string.settings_account_column_watched)
                ),
                valueStyle = FranklinTheme.typography.caption,
                valueColor = { colors.onSurfaceVariant }
            )
            overview.perProfile.forEach { profile -> ProfileSyncRow(profile) }
        }
    }
}

/** One profile's counts. Focusable so the table can be scrolled with the remote. */
@Composable
private fun ProfileSyncRow(profile: ProfileSyncStats) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val avatarColor = remember(profile.avatarColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(profile.avatarColorHex)) }.getOrNull()
    } ?: colors.surfaceContainerHighest
    val counts = listOf(profile.addons, profile.plugins, profile.library, profile.watchProgress, profile.watchedItems)
    Surface(
        onClick = {},
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(FranklinShapes.groupedRow(FranklinShapes.GroupPosition.Middle)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            focusedContainerColor = colors.primary,
            pressedContainerColor = colors.primary
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        SyncTableRow(
            name = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(avatarColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = profile.profileName.firstGraphemeOrNull()?.uppercase() ?: "?",
                            style = FranklinTheme.typography.caption,
                            color = Color.White
                        )
                    }
                    Text(
                        text = profile.profileName,
                        style = FranklinTheme.typography.rowTitle.copy(
                            textDirection = profile.profileName.contentTextDirection()
                        ),
                        color = if (focused) colors.onPrimary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            values = counts.map { "%,d".format(it) },
            valueStyle = FranklinTheme.typography.monoValue,
            valueColor = { index ->
                when {
                    focused -> colors.onPrimary
                    counts[index] > 0 -> colors.onSurface
                    else -> colors.onSurfaceMuted
                }
            }
        )
    }
}

@Composable
private fun SyncTableRow(
    name: @Composable RowScope.() -> Unit,
    values: List<String>,
    valueStyle: TextStyle,
    valueColor: (index: Int) -> Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1.4f), verticalAlignment = Alignment.CenterVertically, content = name)
        values.forEachIndexed { index, value ->
            Text(
                text = value,
                style = valueStyle,
                color = valueColor(index),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
