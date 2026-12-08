@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.jio.franklin.ui.theme.FranklinLayout
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.ThemeColors
import com.nuvio.tv.ui.theme.accentBrush
import com.nuvio.tv.ui.theme.getFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun ThemeSettingsScreen(
    viewModel: ThemeSettingsViewModel = hiltViewModel(),
    onBackPress: () -> Unit
) {
    BackHandler { onBackPress() }

    SettingsStandaloneScaffold(
        title = stringResource(R.string.appearance_title),
        subtitle = stringResource(R.string.appearance_subtitle)
    ) {
        ThemeSettingsContent(viewModel = viewModel)
    }
}

@Composable
fun ThemeSettingsContent(
    viewModel: ThemeSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showFontDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showCustomThemeDialog by remember(uiState.customThemeGradientEnabled) { mutableStateOf(false) }
    var restoreCustomThemeFocus by remember { mutableStateOf(false) }
    var pendingLanguageRestart by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val strLanguageSystem = stringResource(R.string.appearance_language_system)
    val supportedLocales = remember(strLanguageSystem) {
        val tags = listOf(
            "en", "ru", "ar", "bg", "bs", "da", "de", "el", "es", "es-419", "hu", "fr", "in", "it",
            "no", "pl", "pt-PT", "pt-BR", "tr", "uk", "cs", "sk", "sl", "sq", "sr-Latn", "sv", "ta", "ro", "ja",
            "nl", "vi", "hi", "lt", "he", "zh-CN", "zh-TW", "bn", "hr"
        )
        listOf(null to strLanguageSystem) + tags.map { tag ->
            val locale = Locale.forLanguageTag(tag)
            tag to locale.getDisplayName(locale).replaceFirstChar { it.uppercase() }
        }.sortedBy { it.second }
    }
    var selectedTag by remember {
        mutableStateOf(
            context.getSharedPreferences("app_locale", android.content.Context.MODE_PRIVATE)
                .getString("locale_tag", null)?.takeIf { it.isNotEmpty() }
        )
    }
    val currentLocaleName = supportedLocales.firstOrNull { it.first == selectedTag }?.second ?: stringResource(R.string.appearance_language_system)
    val strRestartHint = stringResource(R.string.appearance_language_restart_hint)

    LaunchedEffect(pendingLanguageRestart, showLanguageDialog) {
        if (pendingLanguageRestart && !showLanguageDialog) {
            // Let the dialog window detach before recreating the Activity to avoid focus/window ANRs.
            delay(150)
            context.findActivity()?.recreate()
                ?: Toast.makeText(context, strRestartHint, Toast.LENGTH_LONG).show()
            pendingLanguageRestart = false
        }
    }

    var showAccentDialog by remember { mutableStateOf(false) }
    val accentRowFocusRequester = remember { FocusRequester() }
    LaunchedEffect(showCustomThemeDialog, uiState.availableThemes) {
        if (AppTheme.CUSTOM !in uiState.availableThemes) {
            val wasEditing = showCustomThemeDialog
            showCustomThemeDialog = false
            restoreCustomThemeFocus = false
            if (wasEditing) accentRowFocusRequester.requestFocusAfterFrames()
        } else if (!showCustomThemeDialog && restoreCustomThemeFocus) {
            restoreCustomThemeFocus = false
            accentRowFocusRequester.requestFocusAfterFrames()
        }
    }
    LaunchedEffect(initialFocusRequester) {
        initialFocusRequester?.requestFocusAfterFrames()
    }

    val themeScrollState = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(themeScrollState)
                .padding(bottom = SettingsListBottomPadding),
            verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
        ) {
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_color_theme)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.appearance_accent_colour),
                    subtitle = stringResource(R.string.appearance_color_theme_subtitle),
                    value = uiState.selectedTheme.localizedName(),
                    onClick = { showAccentDialog = true },
                    modifier = Modifier
                        .focusRequester(accentRowFocusRequester)
                        .then(
                            if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester)
                            else Modifier
                        )
                )
                SettingsToggleRow(
                    title = stringResource(R.string.appearance_amoled_mode),
                    subtitle = stringResource(R.string.appearance_amoled_mode_subtitle),
                    checked = uiState.amoledMode,
                    onToggle = {
                        viewModel.onEvent(ThemeSettingsEvent.ToggleAmoledMode(!uiState.amoledMode))
                    }
                )
                if (uiState.amoledMode) {
                    SettingsToggleRow(
                        title = stringResource(R.string.appearance_amoled_surfaces_mode),
                        subtitle = stringResource(R.string.appearance_amoled_surfaces_mode_subtitle),
                        checked = uiState.amoledSurfacesMode,
                        onToggle = {
                            viewModel.onEvent(
                                ThemeSettingsEvent.ToggleAmoledSurfacesMode(!uiState.amoledSurfacesMode)
                            )
                        }
                    )
                }
            }

            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_font_and_language)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.appearance_font),
                    subtitle = stringResource(R.string.appearance_font_subtitle),
                    value = uiState.selectedFont.displayName,
                    onClick = { showFontDialog = true }
                )
                SettingsActionRow(
                    title = stringResource(R.string.appearance_language),
                    subtitle = stringResource(R.string.appearance_language_subtitle),
                    value = currentLocaleName,
                    onClick = { showLanguageDialog = true }
                )
            }

            AmbientModeSettingsCard()
        }
        SettingsVerticalScrollIndicators(state = themeScrollState)
    }

    if (showAccentDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.appearance_accent_colour),
            subtitle = stringResource(R.string.appearance_color_theme_subtitle),
            options = uiState.availableThemes.map { theme ->
                SettingsPickerOption(
                    value = theme,
                    title = theme.localizedName(),
                    leading = { _ -> ThemeSwatch(theme, uiState.customThemeColors) }
                )
            },
            selectedValue = uiState.selectedTheme,
            onOptionSelected = { theme ->
                showAccentDialog = false
                if (theme == AppTheme.CUSTOM) {
                    restoreCustomThemeFocus = true
                    showCustomThemeDialog = true
                } else {
                    viewModel.onEvent(ThemeSettingsEvent.SelectTheme(theme))
                }
            },
            onDismiss = { showAccentDialog = false }
        )
    }

    if (showCustomThemeDialog && AppTheme.CUSTOM in uiState.availableThemes) {
        CustomThemeDialog(
            initialColors = uiState.customThemeColors,
            allowGradient = uiState.customThemeGradientEnabled,
            onSave = { colors ->
                viewModel.onEvent(ThemeSettingsEvent.SaveCustomTheme(colors))
                showCustomThemeDialog = false
            },
            onDismiss = { showCustomThemeDialog = false }
        )
    }

    if (showFontDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.appearance_font_dialog_title),
            options = uiState.availableFonts.map { font ->
                SettingsPickerOption(font, font.displayName, titleFontFamily = getFontFamily(font))
            },
            selectedValue = uiState.selectedFont,
            onOptionSelected = { font ->
                viewModel.onEvent(ThemeSettingsEvent.SelectFont(font))
                showFontDialog = false
            },
            onDismiss = { showFontDialog = false },
            maxHeight = 280.dp
        )
    }

    if (showLanguageDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.appearance_language_dialog_title),
            options = supportedLocales.map { (tag, name) ->
                SettingsPickerOption(tag, name)
            },
            selectedValue = selectedTag,
            onOptionSelected = { tag ->
                val previousTag = selectedTag
                val newTag = tag ?: ""
                context.getSharedPreferences("app_locale", android.content.Context.MODE_PRIVATE)
                    .edit().putString("locale_tag", newTag).apply()
                LocaleCache.localeTag = newTag
                selectedTag = tag
                showLanguageDialog = false
                if (previousTag != tag) {
                    pendingLanguageRestart = true
                }
            },
            onDismiss = { showLanguageDialog = false },
            maxHeight = 280.dp
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** The accent of [theme] as a dot (its gradient, for gradient themes). */
@Composable
private fun ThemeSwatch(theme: AppTheme, customColors: CustomThemeColors) {
    val palette = remember(theme, customColors) { ThemeColors.getColorPalette(theme, customColors) }
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(palette.accentBrush())
    )
}

@Composable
private fun AppTheme.localizedName(): String = when (this) {
    AppTheme.CUSTOM -> stringResource(R.string.theme_color_custom)
    AppTheme.GOLD -> stringResource(R.string.theme_color_gold)
    AppTheme.JADE -> stringResource(R.string.theme_color_jade)
    AppTheme.ROSE_GOLD -> stringResource(R.string.theme_color_rose_gold)
    AppTheme.ARCTIC_BLUE -> stringResource(R.string.theme_color_arctic_blue)
    AppTheme.GRAPHITE -> stringResource(R.string.theme_color_graphite)
    AppTheme.CRIMSON -> stringResource(R.string.theme_color_crimson)
    AppTheme.OCEAN -> stringResource(R.string.theme_color_ocean)
    AppTheme.VIOLET -> stringResource(R.string.theme_color_violet)
    AppTheme.EMERALD -> stringResource(R.string.theme_color_emerald)
    AppTheme.AMBER -> stringResource(R.string.theme_color_amber)
    AppTheme.ROSE -> stringResource(R.string.theme_color_rose)
    AppTheme.WHITE -> stringResource(R.string.theme_color_white)
}
