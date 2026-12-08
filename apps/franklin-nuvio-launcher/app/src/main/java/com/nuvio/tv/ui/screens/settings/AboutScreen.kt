@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.jio.franklin.ui.theme.FranklinLayout
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy

@Composable
fun AboutScreen(
    onNavigateToLicensesAttributions: () -> Unit = {},
    onBackPress: () -> Unit = {}
) {
    BackHandler { onBackPress() }

    SettingsStandaloneScaffold(
        title = stringResource(R.string.about_title),
        subtitle = stringResource(R.string.about_subtitle)
    ) {
        AboutSettingsContent(onNavigateToLicensesAttributions = onNavigateToLicensesAttributions)
    }
}

/** System › About: the version, app updates and the licenses. */
@Composable
fun AboutSettingsContent(
    onNavigateToLicensesAttributions: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null
) {
    LaunchedEffect(initialFocusRequester) {
        initialFocusRequester?.let { runCatching { it.requestFocus() } }
    }
    val firstRowModifier = if (initialFocusRequester != null) {
        Modifier.focusRequester(initialFocusRequester)
    } else {
        Modifier
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = SettingsListBottomPadding),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        SettingsGroupCard(title = stringResource(R.string.settings_about_app_group)) {
            if (AppFeaturePolicy.inAppUpdatesEnabled) {
                SettingsActionRow(
                    title = stringResource(R.string.settings_about_version),
                    value = BuildConfig.VERSION_NAME,
                    trailingIcon = null,
                    onClick = {}
                )
                UpdateChannelSettings(initialFocusRequester)
            } else {
                SettingsActionRow(
                    title = stringResource(R.string.settings_about_version),
                    value = BuildConfig.VERSION_NAME,
                    trailingIcon = null,
                    onClick = {},
                    modifier = firstRowModifier
                )
            }
        }

        SettingsGroupCard(title = stringResource(R.string.settings_about_legal_group)) {
            SettingsActionRow(
                title = stringResource(R.string.about_licenses_attributions),
                subtitle = stringResource(R.string.about_licenses_attributions_subtitle),
                onClick = onNavigateToLicensesAttributions
            )
        }
    }
}
