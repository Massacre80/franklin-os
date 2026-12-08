package com.nuvio.tv.livetv.ui

import com.nuvio.tv.remote.RemoteAction
import com.nuvio.tv.remote.RemoteScreen
import com.nuvio.tv.remote.host.RemoteActionHost

import com.nuvio.tv.livetv.data.LiveTvRepository
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.LocalContentFocusRequester
import com.jio.franklin.ui.components.FranklinButtonEmphasis
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinEmptyState
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.data.CatchupUrlBuilder
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.ChannelNameSchedule
import com.nuvio.tv.livetv.guide.GuideEventTitles
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.descriptionText
import com.nuvio.tv.livetv.model.guideTitleWithSub
import com.nuvio.tv.livetv.model.subTitle
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.OpenGroup
import com.nuvio.tv.livetv.model.effectiveGuideSize
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull

private const val SLOT_MS = 30L * 60L * 1000L
private const val WINDOW_MS = 2L * 60L * 60L * 1000L

private enum class GuideColumn { CHANNEL, PROGRAM }

/** What the cursor currently sits on in a channel row. */
private data class GuideBlock(val startMs: Long, val stopMs: Long, val program: EpgProgram?)

private data class MenuTarget(val channel: LiveChannel, val block: GuideBlock?)

private fun EpgProgram.titleForGuide(englishEvent: Boolean): String =
    if (englishEvent) preferredEnglishEventTitle() ?: title else title

private fun EpgProgram.infoTitleForGuide(englishEvent: Boolean): String {
    val displayTitle = titleForGuide(englishEvent)
    val text = titleMarks(displayTitle).title
    val subtitle = subTitle?.takeUnless {
        englishEvent && (displayTitle != title || GuideEventTitles.isClearlyNonEnglish(it))
    }
    return guideTitleWithSub(text, subtitle)
}

private fun floorSlot(ms: Long) = ms - Math.floorMod(ms, SLOT_MS)

private const val HOUR_BLOCK_MS = 60L * 60L * 1000L

/** Reuse prepared listings while the channel's guide inputs stay unchanged. */
@Composable
private fun rememberGuidePrograms(ch: LiveChannel?, list: List<EpgProgram>, nowMs: Long, pastHours: Int): List<EpgProgram> =
    remember(ch?.key, ch?.catchup?.days, list, Math.floorDiv(nowMs, HOUR_BLOCK_MS), pastHours) {
        if (ch == null) emptyList() else prepareGuidePrograms(ch, list, nowMs, pastHours)
    }

/** The first midnight (device time) after [ms]. */
private fun nextMidnight(ms: Long): Long = java.util.Calendar.getInstance().apply {
    timeInMillis = ms
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    add(java.util.Calendar.DAY_OF_MONTH, 1)
}.timeInMillis

@Composable
fun LiveTvGuideScreen(
    onOpenFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecordings: () -> Unit = {},
    onFindInNuvio: () -> Unit = {},
    onOpenNuvioSearch: () -> Unit = onFindInNuvio,
    /** Find & stream: the show's movie or series page in Nuvio (one clear match). */
    onOpenNuvioTitle: (NuvioTitle) -> Unit = { onFindInNuvio() },
    onReturnToSports: () -> Unit = {},
    /** A recording played here from Recordings or the Calendar: Back goes back to that screen (its route). */
    onReturnTo: (String) -> Unit = {},
    viewModel: LiveTvViewModel = hiltViewModel(),
    onOpenMultiview: () -> Unit = {},
    onOpenSportsMultiview: (Int, String?) -> Unit = { _, _ -> onOpenMultiview() },
    /** Full screen, the Channel Row's Games list: the game you're watching, on the Sports page. */
    onOpenSportsGame: (String) -> Unit = {},
    /** Asked when this screen goes away: false when it's only a Live TV screen on top (full screen, settings…) that Back returns from. */
    leftLiveTv: () -> Boolean = { true }
) {
    // Left Live TV for somewhere else: Recently Watched shows its real order when you come back.
    val leftCheck = androidx.compose.runtime.rememberUpdatedState(leftLiveTv)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { if (leftCheck.value()) viewModel.releaseRecentOrder() }
    }
    // Hold the first draw until the saved settings are read. Before that the guide only has the
    // built-in defaults, and it drew one frame of the old look, then redrew.
    val settingsLoaded by viewModel.settingsLoaded.collectAsStateWithLifecycle()
    if (!settingsLoaded) {
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background))
        return
    }
    LiveTvGuideScreenBody(
        onOpenFullscreen = onOpenFullscreen,
        onOpenSettings = onOpenSettings,
        onOpenRecordings = onOpenRecordings,
        onOpenMultiview = onOpenMultiview,
        onOpenSportsMultiview = onOpenSportsMultiview,
        onFindInNuvio = onFindInNuvio,
        onOpenNuvioSearch = onOpenNuvioSearch,
        onOpenNuvioTitle = onOpenNuvioTitle,
        onReturnToSports = onReturnToSports,
        onReturnTo = onReturnTo,
        onOpenSportsGame = onOpenSportsGame,
        viewModel = viewModel
    )
}

@Composable
private fun LiveTvGuideScreenBody(
    onOpenFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    /** Opens Recordings (the ● button beside the ⚙). */
    onOpenRecordings: () -> Unit = {},
    onOpenMultiview: () -> Unit = {},
    onOpenSportsMultiview: (Int, String?) -> Unit = { _, _ -> onOpenMultiview() },
    onFindInNuvio: () -> Unit = {},
    onOpenNuvioSearch: () -> Unit = onFindInNuvio,
    onOpenNuvioTitle: (NuvioTitle) -> Unit = { onFindInNuvio() },
    /** Full screen was opened from the Sports page: Back goes back there. */
    onReturnToSports: () -> Unit = {},
    onReturnTo: (String) -> Unit = {},
    onOpenSportsGame: (String) -> Unit = {},
    viewModel: LiveTvViewModel = hiltViewModel()
) {
    // Full screen happens right here, TiviMate style: the same video view grows from the
    // preview window to the whole screen and back. The picture never moves to a different
    // view, which is what froze it (or left it loading) on some TVs.
    // Decide before drawing, including when an existing guide receives another request.
    // Multiview handoffs still wait for their profile/channel checks below.
    val queuedSportsHandoff by com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.collectAsStateWithLifecycle()
    var fullscreenShown by remember { mutableStateOf(false) }
    val fullscreen by remember {
        derivedStateOf {
            fullscreenShown || (LiveTvFullscreen.pending && queuedSportsHandoff == null &&
                com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value == null)
        }
    }
    val sportsHandoffOnOpen = remember {
        com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value != null
    }
    // For the smoothness line in the start-up report: guide and full screen counted apart.
    val perfView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(fullscreen) {
        runCatching {
            androidx.metrics.performance.PerformanceMetricsState.getHolderForHierarchy(perfView).state
                ?.putState("LiveTv", if (fullscreen) "Live TV full screen" else "Live TV guide")
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            runCatching {
                androidx.metrics.performance.PerformanceMetricsState.getHolderForHierarchy(perfView).state?.removeState("LiveTv")
            }
        }
    }
    // Where you were browsing when you pressed Play to go full screen; restored
    // when you come back, so you return to the channel you had selected.
    var savedSpot by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var exitFullscreenTick by remember { mutableIntStateOf(0) }
    // Back to the guide with the preview window off: the channel stopped, still highlighted.
    var stoppedKey by remember { mutableStateOf<String?>(null) }
    // Full screen asked for from elsewhere and about to open: the guide mustn't take the
    // highlight meanwhile (it used to land behind the video, so OK and Back did nothing until
    // pressed several times).
    var fullscreenComing by remember { mutableStateOf(false) }
    fun goFullscreen() {
        fullscreenShown = true
    }
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val channelFilters by viewModel.guideFilters.collectAsStateWithLifecycle()
    val filterCoverage by viewModel.guideFilterCoverage.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val user by viewModel.userState.collectAsStateWithLifecycle()
    // Channels being recorded, and the show being recorded (for the REC dot). Uses the show's own
    // times when known, so extra time after it doesn't also put a dot on the next show.
    val recordingsList by viewModel.recordings.collectAsStateWithLifecycle()
    val recordingUntil = remember(recordingsList) {
        recordingsList.filter { it.isRecording }.associate {
            it.channelKey to if (it.programStopMs > it.programStartMs && it.programStartMs > 0L) {
                it.programStartMs to it.programStopMs
            } else {
                it.startedAtMs to it.stopAtMs
            }
        }
    }
    val schedulesList by viewModel.schedules.collectAsStateWithLifecycle()
    val seriesList by viewModel.seriesRules.collectAsStateWithLifecycle()
    // Shows set to record, by channel (for the red dot in the guide).
    val scheduledStarts = remember(schedulesList) { schedulesList.groupBy({ it.channel.key }, { it.startMs }).mapValues { it.value.toSet() } }
    // Reminders by channel, worked out once (each row used to filter the whole list itself, and
    // got a new set every redraw, so no row could ever skip redrawing).
    val reminderStartsByChannel = remember(user.reminders) {
        user.reminders.groupBy({ it.channelKey }, { it.startMs }).mapValues { it.value.toSet() }
    }
    // The guide's width, measured once for every row (see ProgramArea).
    var gridWidthPx by remember { mutableIntStateOf(0) }
    var gridHeightPx by remember { mutableIntStateOf(0) }

    /** The Record item for a show, or null when it can't be recorded (already over, no catch-up). */
    fun recordLabel(ch: LiveChannel, p: EpgProgram?): String? {
        p ?: return null
        if (p.channelNameSchedule != null) return null
        val nowMs = System.currentTimeMillis()
        val onNow = nowMs >= p.startMs && nowMs < p.stopMs
        return when {
            onNow && (recordingUntil.containsKey(ch.key) ||
                recordingUntil.containsKey(com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key))) -> "Stop recording"
            p.startMs in (scheduledStarts[ch.key] ?: scheduledStarts[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)]).orEmpty() -> "Cancel recording"
            p.stopMs <= nowMs -> if (CatchupUrlBuilder.isAvailable(ch, p, nowMs)) "Save to Recordings" else null
            else -> "Record"
        }
    }
    fun seriesLabel(ch: LiveChannel, p: EpgProgram?): String? {
        p ?: return null
        if (p.channelNameSchedule != null) return null
        if (p.stopMs <= System.currentTimeMillis()) return null
        val n = com.nuvio.tv.livetv.data.LiveTvRepository.normalize(titleMarks(p.title).title)
        return if (seriesList.any { !it.matchKeyword && it.channel.key == com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key) && it.norm == n }) "Stop recording series" else "Record series"
    }
    fun doRecord(ch: LiveChannel, p: EpgProgram) {
        val nowMs = System.currentTimeMillis()
        if (nowMs >= p.startMs && nowMs < p.stopMs && (recordingUntil.containsKey(ch.key) ||
                recordingUntil.containsKey(com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)))) viewModel.toggleRecording(ch)
        else viewModel.toggleScheduled(ch, p)
    }
    fun doSeries(ch: LiveChannel, p: EpgProgram, newOnly: Boolean = false) {
        com.nuvio.tv.livetv.record.LiveTvNotice.show(viewModel.toggleSeries(ch, p, newOnly))
    }
    val programs by viewModel.programs.collectAsStateWithLifecycle()
    val presentation by viewModel.guidePresentation.collectAsStateWithLifecycle()
    val displayPrograms = presentation.programOverrides
    val liveEventName = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.livetv_guide_dedicated_event)
    fun guideChannelName(ch: LiveChannel): String {
        val label = presentation.eventLabels[ch.key]
        return if (label?.replaceName == true && ch.key !in user.channelNames) label.englishName ?: liveEventName
        else ch.name
    }
    val status by viewModel.status.collectAsStateWithLifecycle()
    // Playlists added but no channel read yet (the first download of a playlist): no preview,
    // time ruler or group chips yet, only the empty state; channels appear as they're read. The
    // update's progress shows once, in the corner toast (LiveTvLoadingHost), not on this page.
    val hasAnyChannels by viewModel.hasAnyChannels.collectAsStateWithLifecycle()
    val guideShell = ui.hasSources && hasAnyChannels
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    // A channel playing in the preview window: keep the TV awake (no screen saver), like full
    // screen does (full screen keeps it awake too; see KeepScreenAwake).
    val previewPlaying = playback.channelKey != null && (playback.isPlaying || playback.isBuffering) && !playback.userPaused
    KeepScreenAwake(previewPlaying)
    val now by viewModel.now.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    PauseLiveTvInBackground(viewModel.playback)

    // Keep the shared player alive while the guide is on screen.
    DisposableEffect(Unit) {
        viewModel.playback.attach()
        onDispose { viewModel.playback.detach() }
    }
    // Sports Multiview releases its owners before sending this key. Wait until this guide is
    // the resumed destination, then resolve the source again under the current profile rules.
    val sportsHandoff = queuedSportsHandoff
    if (sportsHandoff != null) {
        val source: com.nuvio.tv.livetv.sports.SportsWatchViewModel = hiltViewModel()
        val owner = LocalLifecycleOwner.current
        DisposableEffect(source, sportsHandoff) {
            val lease = source.acquireViewing()
            onDispose {
                lease.close()
                // Leaving before resolution abandons this request, without clearing a newer one.
                com.nuvio.tv.livetv.sports.SportsWatchLaunch.cancelSingleHandoff(sportsHandoff)
            }
        }
        LaunchedEffect(sportsHandoff, owner) {
            val handoff = sportsHandoff
            fullscreenComing = true
            owner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            val channel = withTimeoutOrNull(15_000L) {
                combine(source.currentProfile, source.allowedChannels) { profile, allowed ->
                    profile to allowed.firstOrNull { it.key == handoff.channelKey && source.mayPlay(it) }
                }.first { (profile, channel) -> profile != handoff.profileId || channel != null }.second
            }
            // Loading a fresh source may have outlasted this destination's resumed state.
            owner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            if (com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value != handoff) return@LaunchedEffect
            LiveTvFullscreen.pending = false
            if (channel == null || source.currentProfile.value != handoff.profileId || !source.mayPlay(channel)) {
                viewModel.playback.stop()
                fullscreenShown = false
                fullscreenComing = false
                com.nuvio.tv.livetv.sports.SportsWatchLaunch.cancelSingleHandoff(handoff)
                com.nuvio.tv.livetv.record.LiveTvNotice.show("This stream is no longer available for this profile.")
                return@LaunchedEffect
            }
            viewModel.preview(channel)
            handoff.eventId?.let(com.nuvio.tv.livetv.sports.SportsLaunch::openedFromSports)
            com.nuvio.tv.livetv.sports.SportsLaunch.pickGame(handoff.eventId, channel.key)
            fullscreenShown = true
            fullscreenComing = false
            com.nuvio.tv.livetv.sports.SportsWatchLaunch.finishSingleHandoff(handoff, source.currentProfile.value)
        }
    }
    // Preview window off: nothing plays behind the guide. Not when the guide is only on its way
    // to full screen (a game opened from Sports, the home screen row, a reminder, search…):
    // stopping then left full screen on "Nothing playing".
    LaunchedEffect(settings.showPreview) {
        if (!settings.showPreview && !LiveTvFullscreen.pending && !fullscreenComing && !fullscreen &&
            com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value == null) viewModel.playback.stop()
    }

    val gridFocus = remember { FocusRequester() }
    val guideFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val groupsFocus = remember { FocusRequester() }
    val contentFocus = LocalContentFocusRequester.current
    // Selecting Live TV in the launcher's top bar must not pull focus into the guide: focus stays
    // on the tab (Down enters the guide through [contentFocus]).
    val topBarHasFocus by androidx.compose.runtime.rememberUpdatedState(com.nuvio.tv.LocalTopBarHasFocus.current)
    val screenTop = com.nuvio.tv.LocalLauncherScreenPadding.current.calculateTopPadding()

    var column by remember { mutableStateOf(GuideColumn.CHANNEL) }
    var row by remember { mutableIntStateOf(0) }
    var cursorMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var windowStart by remember { mutableLongStateOf(floorSlot(System.currentTimeMillis())) }
    var leftTapPending by remember { mutableStateOf(false) }
    var lastVerticalAt by remember { mutableStateOf(0L) }
    var okHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var okDuringScroll by remember { mutableStateOf(false) }
    var lastHeldLeftAt by remember { mutableStateOf(0L) }
    // "Browse by channel name": the highlight is on the channel name itself (OK plays it,
    // Right steps into its shows).
    var nameFocus by remember { mutableStateOf(false) }
    // Manage visibility (TiviMate style): every channel in the group, hidden ones included.
    var visibilityMode by remember { mutableStateOf(false) }
    // Reorder channels: on while reordering (several channels can be moved one after another);
    // the channel picked up (null between moves), and the group's list while you move them.
    var reorderActive by remember { mutableStateOf(false) }
    var reorderKey by remember { mutableStateOf<String?>(null) }
    var reorderList by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var reorderGroupId by remember { mutableStateOf("") }
    var copyPickerFor by remember { mutableStateOf<LiveChannel?>(null) }
    // After saving a new order, keep showing it until the group reloads in that order
    // (otherwise the cursor lands on the channel's old spot for a moment).
    var savedOrder by remember { mutableStateOf<List<LiveChannel>?>(null) }
    // Reorder groups: the group being moved, and the group order while you move it.
    var groupReorderId by remember { mutableStateOf<String?>(null) }
    // Reorder groups is open (a group in hand or not), the groups ticked to move together
    // (hold OK), and where the highlight goes after a move.
    var groupReorderMode by remember { mutableStateOf(false) }
    var groupTicked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var groupReorderFocus by remember { mutableStateOf<String?>(null) }
    var groupWorking by remember { mutableStateOf<List<ChannelGroup>>(emptyList()) }
    // Manage visibility for groups: every group (hidden ones too) and which ones are hidden.
    var groupVisibilityList by remember { mutableStateOf<List<ChannelGroup>?>(null) }
    var groupHiddenPending by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Manage group visibility: the group highlighted in it, and a group to put the highlight on
    // (scrolled to first; the number makes each ask new). Opening, saving and the hide/show all
    // question keep you where you were instead of going back to the top of the list.
    var groupVisibilityFocus by remember { mutableStateOf<String?>(null) }
    var groupJump by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun jumpToGroup(id: String?) { if (id != null) groupJump = id to ((groupJump?.second ?: 0) + 1) }
    // Hide all / show all (Left / Right while managing visibility) ask first: one stray Left
    // used to hide everything.
    var bulkVisibility by remember { mutableStateOf<BulkVisibility?>(null) }
    // Parental controls: the group waiting for its PIN (and whether that removes the lock).
    var pinGroup by remember { mutableStateOf<ChannelGroup?>(null) }
    var pinWrong by remember { mutableStateOf(false) }
    var pinRemovesLock by remember { mutableStateOf(false) }
    val playlistNames by viewModel.playlistNames.collectAsStateWithLifecycle()
    var savedMovedKey by remember { mutableStateOf<String?>(null) }
    var visibilityChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var pendingHidden by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Pick favorites (several at once, TiviMate style): a group's channels, ★ on the ones picked.
    var favoritesMode by remember { mutableStateOf(false) }
    var favoritesChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var pendingFavorites by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Copy channels to a group (several at once): a group's channels, ✓ on the ones picked.
    var copyPickMode by remember { mutableStateOf(false) }
    var copyPickChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var copyPicked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var copyTargetPicker by remember { mutableStateOf(false) }
    // A channel to move the cursor to once it's in the list (after a group switch, etc).
    var highlightKey by remember { mutableStateOf<String?>(null) }
    // Manage visibility / Reorder groups: the list in the group panel.
    val groupsListState = rememberLazyListState()
    // The header row's Group dropdown: open, and its pill (focused after managing groups, and by
    // Left in full screen).
    var groupPickerOpen by remember { mutableStateOf(false) }
    val groupPickerFocus = remember { FocusRequester() }
    var pickerOnReturn by remember { mutableStateOf(false) }
    // The header row's channel search. Its text is kept here (typing can't wait for the guide's
    // state); the results are the view model's Search list.
    var searchText by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(if (viewModel.isSearching()) viewModel.uiState.value.searchQuery else "")
    }
    var menuTarget by remember { mutableStateOf<MenuTarget?>(null) }
    var guideGearOpen by remember { mutableStateOf(false) }
    var guideFiltersOpen by remember { mutableStateOf(false) }
    val guideGearFocus = remember { FocusRequester() }
    /** Schedule a Recording (long-press menu): the channel it's for. */
    var manualRecordingFor by remember { mutableStateOf<LiveChannel?>(null) }
    var infoTarget by remember { mutableStateOf<MenuTarget?>(null) }
    // Program info opened from the hold-OK menu: Back goes back to that menu (on Program info).
    var infoFromMenu by remember { mutableStateOf(false) }
    var menuOnInfo by remember { mutableStateOf(false) }
    var audioOptions by remember { mutableStateOf<List<com.nuvio.tv.livetv.player.LiveTrackOption>?>(null) }
    var textPrompt by remember { mutableStateOf<TextPrompt?>(null) }
    var groupMenu by remember { mutableStateOf<ChannelGroup?>(null) }
    var epgPickerFor by remember { mutableStateOf<LiveChannel?>(null) }
    var logoPickerFor by remember { mutableStateOf<LiveChannel?>(null) }
    var logoPanelFocusTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(epgPickerFor) { if (epgPickerFor != null) viewModel.ensureEpgDetails() }
    // The guides' channel lists are only kept while Assign EPG or the logo picker is open.
    val epgListsOpen = epgPickerFor != null || logoPickerFor != null
    DisposableEffect(epgListsOpen) { onDispose { if (epgListsOpen) viewModel.releaseEpgLists() } }
    var epgPanelFocusTick by remember { mutableIntStateOf(0) }
    val epgSources by viewModel.epgSources.collectAsStateWithLifecycle()
    val epgListsLoading by viewModel.epgListsLoading.collectAsStateWithLifecycle()
    val epgAutoMatches by viewModel.epgAutoMatches.collectAsStateWithLifecycle()
    var gridFocused by remember { mutableStateOf(false) }
    var longPressFired by remember { mutableStateOf(false) }
    var numberBuffer by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // "Unassigned channels" (from the Assign EPG panel): only channels with no guide data.
    var epgUnassignedOnly by remember { mutableStateOf(false) }
    val channels = when {
        visibilityMode -> visibilityChannels
        favoritesMode -> favoritesChannels
        copyPickMode -> copyPickChannels
        reorderActive -> reorderList
        savedOrder != null -> savedOrder!!
        epgUnassignedOnly -> ui.channels.filter { programs[it.key].isNullOrEmpty() }
        else -> ui.channels
    }
    /** The highlight onto the header row's Group dropdown (the channels when there isn't one). */
    fun focusGroupPicker() {
        scope.launch {
            repeat(2) { androidx.compose.runtime.withFrameNanos { } }
            if (runCatching { groupPickerFocus.requestFocus() }.isFailure) runCatching { gridFocus.requestFocus() }
        }
    }
    fun finishChannelVisibility() {
        val all = visibilityChannels
        val shown = all.filter { it.key !in pendingHidden }
        val keep = all.getOrNull(row)?.takeIf { it.key !in pendingHidden }
            ?: all.drop(row + 1).firstOrNull { it.key !in pendingHidden }
            ?: all.take(row).lastOrNull { it.key !in pendingHidden }
        val slot = (row - listState.firstVisibleItemIndex).coerceAtLeast(0)
        val slotOffset = listState.firstVisibleItemScrollOffset
        viewModel.saveVisibility(all, pendingHidden)
        val rows = ui.stations?.rows(shown)
        savedOrder = rows?.channels ?: shown
        savedMovedKey = keep?.key
        visibilityMode = false
        row = savedOrder.orEmpty().indexOfFirst { it.key == ui.rowKey(keep?.key, rows) }.coerceAtLeast(0)
        scope.launch {
            delay(40)
            listState.scrollToItem((row - slot).coerceAtLeast(0), if (row - slot >= 0) slotOffset else 0)
            runCatching { gridFocus.requestFocus() }
        }
    }
    fun finishGroupVisibility() {
        val all = groupVisibilityList.orEmpty()
        viewModel.saveGroupVisibility(all, groupHiddenPending)
        if (ui.selectedGroupId in groupHiddenPending) viewModel.selectGroup(ui.defaultGroupId)
        groupVisibilityList = null
        groupVisibilityFocus = null
        focusGroupPicker()
    }
    val selectedGroupTitle = ui.groups.firstOrNull { it.id == ui.selectedGroupId }?.title ?: "All channels"
    // The group on screen gets its listings for every day ahead (Guide Days Ahead), in the
    // background, so scrolling ahead in it doesn't run out after half a day.
    // Also after a guide update, which keeps only the hours around now in memory.
    val guideGeneration by viewModel.guideGeneration.collectAsStateWithLifecycle()
    // Read extra hours only for the displayed rows and a small scroll margin. This also
    // covers rows beyond the group's first 400 without keeping every channel's future days.
    // In steps of 8 rows (a window of 40 that always covers 8 above and 24 below): asked again
    // every 8 rows instead of at every press, without copying the whole group each time.
    val rangeStep = row / 8
    val rangeKeys = remember(channels, rangeStep) {
        val from = (rangeStep * 8 - 8).coerceIn(0, channels.size)
        channels.subList(from, minOf(from + 40, channels.size)).map { it.key }
    }
    LaunchedEffect(windowStart, rangeKeys, guideGeneration, settings.epgOffsetMinutes) {
        viewModel.ensureGuideRange(windowStart - 2 * 3_600_000L,
            windowStart + guideWindowMs(settings) + 6 * 3_600_000L, rangeKeys)
    }
    LaunchedEffect(ui.selectedGroupId, ui.channels.size, guideGeneration, settings.epgOffsetMinutes) {
        delay(400) // flicking through groups: only the one you stop on
        viewModel.ensureGroupFullRange(ui.channels.map { it.key })
    }

    // A different group opens at its top. (It used to jump to the playing channel when that
    // channel was in the group too, e.g. after playing it from Favorites.) Opening Live TV and
    // coming back from full screen still land on the playing channel: that goes through
    // highlightKey below. The list just changing size keeps the cursor where it is.
    var cursorGroupId by remember { mutableStateOf<String?>(null) }
    var previousRows by remember { mutableStateOf(emptyList<LiveChannel>()) }
    var previouslyGrouped by remember { mutableStateOf(false) }
    LaunchedEffect(ui.selectedGroupId, channels.size, ui.stations) {
        val keep = if (previouslyGrouped || ui.stations != null) previousRows.getOrNull(row)?.key else null
        previousRows = channels
        previouslyGrouped = ui.stations != null
        if (highlightKey != null) return@LaunchedEffect
        val groupChanged = cursorGroupId != null && cursorGroupId != ui.selectedGroupId
        val first = cursorGroupId == null
        cursorGroupId = ui.selectedGroupId
        if (groupChanged) {
            row = 0
            listState.scrollToItem(0)
        } else if (first) {
            val playingIdx = channels.indexOfFirst { it.key == ui.rowKey(playback.channelKey) }
            row = if (playingIdx >= 0) playingIdx else row.coerceIn(0, (channels.size - 1).coerceAtLeast(0))
            listState.scrollToItem((row - 2).coerceAtLeast(0))
        } else {
            val at = keep?.let { key -> channels.indexOfFirst { it.key == ui.rowKey(key) } } ?: -1
            row = if (at >= 0) at else row.coerceIn(0, (channels.size - 1).coerceAtLeast(0))
        }
    }
    // Keep the window anchored on "now" while the user is not browsing ahead.
    LaunchedEffect(now) {
        if (column == GuideColumn.CHANNEL) {
            windowStart = floorSlot(now)
            cursorMs = now
        }
    }
    // Opening Live TV from the menu: the channels, in the group it opens on. Coming back from
    // full screen: stay on the channel (Left in full screen: the Group dropdown).
    LaunchedEffect(Unit) {
        delay(150)
        if (fullscreenComing || fullscreen) return@LaunchedEffect
        val returning = viewModel.consumeReturningFromFullscreen()
        val toGroups = returning && viewModel.consumeGroupsOnReturn()
        if (returning && !toGroups) {
            nameFocus = viewModel.settings.value.browseByChannelName
            runCatching { gridFocus.requestFocus() }
        } else {
            val loaded = viewModel.awaitGroups()
            // "Open on" Favorites or Default group: opening Live TV starts there every time
            // (not the group from earlier in this session, or the last channel's group).
            if (!returning && viewModel.settings.value.openGroup != OpenGroup.LAST && loaded != null) {
                viewModel.selectGroup(viewModel.openingGroupId(loaded))
            }
            delay(100)
            if (toGroups) focusGroupPicker()
            else if (!topBarHasFocus) {
                nameFocus = viewModel.settings.value.browseByChannelName
                runCatching { gridFocus.requestFocus() }
            }
        }
    }
    LaunchedEffect(numberBuffer) {
        if (numberBuffer.isEmpty()) return@LaunchedEffect
        delay(1_200)
        val n = numberBuffer.toIntOrNull()
        numberBuffer = ""
        if (n != null) {
            val idx = channels.indexOfFirst { it.number == n }
            if (idx >= 0) {
                row = idx
            } else {
                viewModel.channelByNumber(n)?.let { target ->
                    viewModel.selectGroup(ui.groupFor(target))
                    highlightKey = target.key
                }
            }
        }
    }

    /** Leaving full screen for the guide with the preview window off: playing stops (nothing to see it in). */
    fun stopIfNoPreview() {
        if (settings.showPreview) return
        stoppedKey = playback.channelKey
        viewModel.playback.stop()
    }
    /** Stop playback (the remote's Stop button or a button given that action), preview or not. */
    fun stopPlaying() {
        if (playback.channelKey == null) return
        stoppedKey = playback.channelKey
        viewModel.playback.stop()
    }
    // Going back in time on catch-up channels: fetch their full catch-up archive (many guide
    // files only reach about a day back; the provider keeps up to a week or more).
    LaunchedEffect(windowStart < System.currentTimeMillis() - 6 * 3_600_000L, row / 6, channels.size) {
        if (windowStart >= System.currentTimeMillis() - 6 * 3_600_000L || channels.isEmpty()) return@LaunchedEffect
        delay(300)
        val from = (row - 6).coerceAtLeast(0)
        val to = (row + 14).coerceAtMost(channels.size)
        viewModel.loadCatchupArchive(channels.subList(from, to))
    }
    // Channels on screen with nothing from the guide file: ask the provider's API for them.
    LaunchedEffect(row / 6, channels.size) {
        if (channels.isEmpty()) return@LaunchedEffect
        delay(600)
        val from = (row - 6).coerceAtLeast(0)
        val to = (row + 14).coerceAtMost(channels.size)
        viewModel.loadMissingListings(channels.subList(from, to))
    }
    // Leaving full screen: the guide lands on the channel you were watching (in its group,
    // at the current time), not where you'd been browsing before going full screen.
    val channelsNow = androidx.compose.runtime.rememberUpdatedState(channels)
    LaunchedEffect(exitFullscreenTick) {
        if (exitFullscreenTick == 0) return@LaunchedEffect
        val spot = savedSpot
        savedSpot = null
        val playing = playback.channelKey ?: stoppedKey
        stoppedKey = null
        if (playing != null) {
            // The group you watched it in (a Quick Channels list: Favorites, your own group…) if it
            // was another one; else stay in the group you were in if the channel's there;
            // otherwise its own group.
            val u = viewModel.userState.value
            val watchedIn = u.lastGroupId
            val playingCh = viewModel.channelByKey(playing)
            if (watchedIn != null && watchedIn != ui.selectedGroupId && playingCh != null &&
                ui.groups.any { it.id == watchedIn } && channelInGroup(playingCh, watchedIn, u)
            ) {
                viewModel.selectGroup(watchedIn)
            } else if (channels.none { it.key == ui.rowKey(playing) }) {
                viewModel.displayChannels.value.firstOrNull { it.key == playing }?.groupId?.let { viewModel.selectGroup(it) }
            }
            highlightKey = playing
            windowStart = floorSlot(System.currentTimeMillis())
        } else if (spot != null) {
            viewModel.selectGroup(spot.first)
            spot.second?.let { highlightKey = it }
        }
        delay(80)
        if (pickerOnReturn) {
            pickerOnReturn = false
            focusGroupPicker()
        } else {
            // Back on the playing channel, with the highlight in the channels (not up in the top
            // bar). The grid comes back from under full screen over a few frames, and the top bar
            // reappears at the same moment: one try was sometimes too early, leaving the
            // highlight in the bar and the cursor on the row you were on before.
            repeat(20) {
                val rows = channelsNow.value
                val idx = if (playing != null) rows.indexOfFirst { it.key == ui.rowKey(playing) } else -1
                if (idx >= 0 && row != idx) {
                    row = idx
                    column = GuideColumn.CHANNEL
                    runCatching { listState.scrollToItem((idx - 2).coerceAtLeast(0)) }
                }
                runCatching { gridFocus.requestFocus() }
                delay(50)
                if (gridFocused && (idx < 0 || row == idx)) return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(fullscreen) { LiveTvFullscreen.active.value = fullscreen }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            LiveTvFullscreen.active.value = false
            com.nuvio.tv.livetv.sports.SportsLaunch.dropReturn()
        }
    }
    // Full screen asked for from elsewhere (home screen row, reminders, search…).
    val fullscreenRequests by LiveTvFullscreen.requests.collectAsStateWithLifecycle()
    LaunchedEffect(fullscreenRequests) {
        if (com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value != null) return@LaunchedEffect
        if (!LiveTvFullscreen.pending) return@LaunchedEffect
        fullscreenComing = true
        fullscreenShown = true
        LiveTvFullscreen.pending = false
        // A recording picked in Recordings or the Calendar.
        com.nuvio.tv.livetv.record.RecordingLaunch.take()?.let { r ->
            if (!viewModel.playRecording(r.recordingId, r.fromStart, r.poster)) {
                com.nuvio.tv.livetv.record.LiveTvNotice.show("That recording can't be played")
                fullscreenShown = false
                com.nuvio.tv.livetv.record.RecordingLaunch.takeReturn()?.let { onReturnTo(it) }
                fullscreenComing = false
                return@LaunchedEffect
            }
        }
        // Sports: a replay asked for while the guide was already open.
        com.nuvio.tv.livetv.sports.SportsLaunch.takeCatchup()?.let { c ->
            viewModel.channelByKey(c.channelKey)?.let { ch -> viewModel.playCatchup(ch, c.program) }
        }
    }
    // Opening Live TV (or coming back from full screen):
    //  1. "Auto-play last channel" (once per app launch) goes straight to full screen.
    //  2. Otherwise, if something is already playing, highlight it.
    //  3. Otherwise "Resume last channel in preview" starts the last channel in the preview.
    LaunchedEffect(Unit) {
        if (sportsHandoffOnOpen || com.nuvio.tv.livetv.sports.SportsWatchLaunch.singleHandoff.value != null) return@LaunchedEffect
        // Sports: "Watch from the start" on a game (a replay through the channel's catch-up).
        com.nuvio.tv.livetv.sports.SportsLaunch.takeCatchup()?.let { c ->
            val ch = viewModel.channelByKey(c.channelKey)
            if (ch != null && viewModel.playCatchup(ch, c.program)) {
                goFullscreen()
                return@LaunchedEffect
            }
        }
        if (viewModel.playbackState.value.channelKey == null) viewModel.autoPlayCandidate()?.let { ch ->
            viewModel.preview(ch)
            goFullscreen()
            return@LaunchedEffect
        }
        val target = viewModel.channelByKey(viewModel.playbackState.value.channelKey)
            ?: viewModel.resumeCandidate()?.also { viewModel.preview(it) }
            ?: return@LaunchedEffect
        // Only change group when coming back from full screen, or when "Open on" is Last group.
        // Then it's the group you watched in (a custom group stays a custom group), not the
        // channel's original playlist group. With Favorites / Default group the channel is only
        // highlighted when it's in the group Live TV opened on.
        val mayChangeGroup = viewModel.isReturningFromFullscreen() || viewModel.settings.value.openGroup == OpenGroup.LAST
        val group = viewModel.groupToShow(target)
        if (group != null) {
            if (!mayChangeGroup) return@LaunchedEffect
            viewModel.selectGroup(group)
        }
        highlightKey = target.key
    }
    LaunchedEffect(highlightKey, channels) {
        val key = highlightKey ?: return@LaunchedEffect
        val idx = channels.indexOfFirst { it.key == ui.rowKey(key) }
        if (idx < 0) return@LaunchedEffect
        row = idx
        column = GuideColumn.CHANNEL
        cursorGroupId = ui.selectedGroupId
        listState.scrollToItem((idx - 2).coerceAtLeast(0))
        highlightKey = null
    }

    // Back: from the header row up to the top bar. In the channels: leave program browsing, then
    // the search results, then up to the top bar.
    val topBarFocused = com.nuvio.tv.LocalTopBarHasFocus.current
    val focusTopBar = com.nuvio.tv.LocalFocusTopBar.current
    // Not while full screen is up: Back there belongs to the player (it closes its panels, then
    // leaves full screen), and this one would only move the highlight to the hidden top bar.
    BackHandler(enabled = !topBarFocused && !fullscreen) {
        when {
            !gridFocused -> focusTopBar()
            column == GuideColumn.PROGRAM -> {
                column = GuideColumn.CHANNEL
                windowStart = floorSlot(now)
                cursorMs = now
            }
            // Browse by channel name: from the shows, Back goes to the channel name first.
            settings.browseByChannelName && !nameFocus -> nameFocus = true
            // Back from search results: the group you were in before searching.
            viewModel.isSearching() -> {
                viewModel.leaveSearch()
                searchText = ""
                row = 0
                column = GuideColumn.CHANNEL
                windowStart = floorSlot(now)
                cursorMs = now
                scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
            }
            else -> focusTopBar()
        }
    }

    // Reorder, Hide channels, Copy and Favorites: Back saves and leaves the mode.
    fun finishReorder() {
        viewModel.saveOrder(reorderGroupId, reorderList.map { it.key })
        savedOrder = ui.stations?.rows(reorderList)?.channels ?: reorderList
        savedMovedKey = reorderKey ?: reorderList.getOrNull(row)?.key
        reorderKey = null
        reorderActive = false
    }
    fun finishCopyPick() {
        if (copyPicked.isEmpty()) copyPickMode = false else copyTargetPicker = true
    }
    fun finishFavorites() {
        val all = favoritesChannels
        val before = all.count { it.key in user.favorites }
        val after = all.count { it.key in pendingFavorites }
        viewModel.saveFavorites(all, pendingFavorites)
        favoritesMode = false
        com.nuvio.tv.livetv.record.LiveTvNotice.show(
            when {
                after == before -> "$after ${if (after == 1) "favorite" else "favorites"} in this group"
                after > before -> "Added ${after - before} to Favorites"
                else -> "Removed ${before - after} from Favorites"
            }
        )
    }
    // The remote's Back reaches back callbacks, not the grid's key handler (predictive back), so
    // the modes' Back is here; declared after the guide's own Back, so it comes first.
    BackHandler(enabled = !fullscreen && (reorderActive || visibilityMode || copyPickMode || favoritesMode)) {
        when {
            reorderActive -> finishReorder()
            visibilityMode -> finishChannelVisibility()
            copyPickMode -> finishCopyPick()
            favoritesMode -> finishFavorites()
        }
    }

    fun findInNuvio(program: EpgProgram, channel: LiveChannel?) {
        // One clear match: its page in Nuvio. Otherwise search (for a series with a
        // "Show - Episode" title, the show's name).
        viewModel.findInNuvio(program, channel, onTitle = onOpenNuvioTitle) { title ->
            LiveTvSearchBridge.request(title)
            onFindInNuvio()
        }
    }

    val focusedChannel = channels.getOrNull(row)
    val focusedPrograms = rememberGuidePrograms(
        focusedChannel, (displayPrograms[focusedChannel?.key] ?: programs[focusedChannel?.key]).orEmpty(),
        now, settings.epgPastHours,
    )

    fun blockAt(list: List<EpgProgram>, at: Long): GuideBlock {
        list.firstOrNull { at >= it.startMs && at < it.stopMs }?.let { return GuideBlock(it.startMs, it.stopMs, it) }
        // A gap between two listed shows: the whole gap is one block (one highlight, one press
        // of Right to get past it), like a show with no information.
        val before = list.lastOrNull { it.stopMs <= at }
        val after = list.firstOrNull { it.startMs > at }
        // Already aired on a catch-up channel: an hour at a time, so each part can be replayed.
        if (at < now && focusedChannel?.catchup != null) {
            val hourStart = at - Math.floorMod(at, 3_600_000L)
            val s = maxOf(hourStart, before?.stopMs ?: Long.MIN_VALUE)
            val e = minOf(hourStart + 3_600_000L, after?.startMs ?: Long.MAX_VALUE, now)
            if (e > s) return GuideBlock(s, e, null)
        }
        if (before != null && after != null) return GuideBlock(before.stopMs, after.startMs, null)
        // Before the first or after the last listing (or no listings at all): 30 minute slots,
        // trimmed against the neighbouring show.
        var s = floorSlot(at)
        var e = s + SLOT_MS
        before?.let { if (it.stopMs > s) s = it.stopMs }
        after?.let { if (it.startMs < e) e = it.startMs }
        return GuideBlock(s, e, null)
    }

    val focusedBlock: GuideBlock? = focusedChannel?.let {
        if (column == GuideColumn.PROGRAM) blockAt(focusedPrograms, cursorMs) else blockAt(focusedPrograms, now)
    }

    // A future portal listing may gain its archive id only after it airs. Refresh the
    // selected past schedule when browsing it; opening the guide does not fan out requests.
    LaunchedEffect(focusedChannel?.key, focusedBlock?.program?.startMs, focusedBlock?.program?.channelNameSchedule,
        focusedBlock?.program?.providerSourceIdentity, focusedBlock?.program?.providerProgramId, column) {
        val channel = focusedChannel ?: return@LaunchedEffect
        val program = focusedBlock?.program ?: return@LaunchedEffect
        if (program.channelNameSchedule != null || column != GuideColumn.PROGRAM || channel.stalkerRef == null ||
            program.stopMs > System.currentTimeMillis() || (!program.providerProgramId.isNullOrBlank() &&
                program.providerSourceIdentity == channel.stalkerRef.sourceIdentity)
        ) return@LaunchedEffect
        delay(300)
        viewModel.ensureChannelSchedule(channel.key)
    }

    // The info panel follows the highlighted channel.
    val headerChannel = focusedChannel
    val headerBlock = focusedBlock
    // Down from the launcher's top bar lands on the top of the page: the Watch Live buttons when
    // the info panel shows them, otherwise the guide (then Down again: groups row, then channels).
    val heroEntry = guideShell && settings.showProgramDetails && headerChannel != null

    fun ensureRowVisible(target: Int) {
        scope.launch {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) return@launch
            // The first row wholly on screen: at the bottom of a list that's a little taller than
            // the screen, the top row is partly hidden behind the timeline. Going back up to it
            // (or wrapping round from the bottom) used to leave it there, cut off.
            val first = visible.firstOrNull { it.offset >= info.viewportStartOffset }?.index ?: visible.first().index
            val fullyVisible = visible.count { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
            val last = first + (fullyVisible - 1).coerceAtLeast(0)
            when {
                target < first -> listState.scrollToItem(target)
                target > last -> listState.scrollToItem((target - fullyVisible + 1).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(savedOrder, ui.channels) {
        val order = savedOrder ?: return@LaunchedEffect
        if (ui.channels.map { it.key } != order.map { it.key }) {
            delay(3_000) // the reload normally arrives well before this
        }
        val moved = savedMovedKey
        savedOrder = null
        savedMovedKey = null
        val idx = ui.channels.indexOfFirst { it.key == ui.rowKey(moved) }
        if (idx >= 0) {
            row = idx
            ensureRowVisible(idx)
        }
    }

    fun playChannel(ch: LiveChannel) {
        val alreadyPreviewing = ui.rowKey(playback.channelKey) == ch.key && playback.catchupTitle == null
        if (!alreadyPreviewing || playback.channelKey == ch.key) viewModel.previewGuideChannel(ch)
        if (!settings.showPreview || settings.openFullscreenOnSelect || alreadyPreviewing) goFullscreen()
    }

    fun activate() {
        if (!ui.hasSources) { onOpenSettings(); return }
        val ch = focusedChannel ?: return
        if (column == GuideColumn.CHANNEL) { playChannel(ch); return }
        val block = focusedBlock ?: return
        when {
            now >= block.startMs && now < block.stopMs -> playChannel(ch)
            block.stopMs <= now && block.program != null &&
                CatchupUrlBuilder.isAvailable(ch, block.program, now) -> {
                if (viewModel.playCatchup(ch, block.program)) goFullscreen()
            }
            // A time with nothing listed (or only "No information"): replayed by the clock,
            // named after the channel. Portals replay listed shows only.
            block.stopMs <= now && block.program == null && ch.stalkerRef == null &&
                CatchupUrlBuilder.isAvailable(ch.catchup, block.startMs, now) -> {
                if (viewModel.playCatchup(ch, EpgProgram(startMs = block.startMs, stopMs = block.stopMs, title = ch.name))) goFullscreen()
            }
            else -> { infoFromMenu = false; infoTarget = MenuTarget(ch, block) }
        }
    }

    fun moveRow(delta: Int) {
        if (channels.isEmpty()) return
        row = when {
            // One step past the end wraps around to the top; paging stops at the ends. (Up on the
            // first channel leaves the list for the header row, so it never wraps.)
            delta == 1 && row == channels.lastIndex -> 0
            else -> (row + delta).coerceIn(0, channels.lastIndex)
        }
        ensureRowVisible(row)
    }

    // The cursor is always on a program. "CHANNEL" now just means "resting on what's on now"
    // (the guide keeps following the clock); "PROGRAM" means browsing ahead or back in time.
    fun moveRight() {
        if (focusedChannel == null) return
        if (column == GuideColumn.CHANNEL) {
            column = GuideColumn.PROGRAM
            cursorMs = now
        }
        val block = blockAt(focusedPrograms, cursorMs)
        val limit = now + settings.epgFutureDays * 24L * 60 * 60 * 1000
        if (block.stopMs >= limit) return
        cursorMs = block.stopMs
        while (cursorMs >= windowStart + guideWindowMs(settings) - SLOT_MS / 2) windowStart += SLOT_MS
    }

    fun resetToNow() {
        column = GuideColumn.CHANNEL
        windowStart = floorSlot(now)
        cursorMs = now
    }

    fun selectGuideGroup(group: ChannelGroup) {
        if (group.locked) {
            pinGroup = group
            pinWrong = false
        } else {
            if (group.id != ui.selectedGroupId) {
                viewModel.selectGroup(group.id)
                row = 0
            }
            resetToNow()
            nameFocus = settings.browseByChannelName
            scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
        }
    }

    /**
     * Typing in the header row's search: the channel list shows the matches as you type (the
     * view model's Search list). Emptied, the guide goes back to the group it was on before.
     */
    fun updateSearch(text: String) {
        val wasSearching = viewModel.isSearching()
        searchText = text
        if (text.isNotBlank()) viewModel.setSearchQuery(text)
        else if (wasSearching) viewModel.leaveSearch()
        row = 0
        resetToNow()
        scope.launch { listState.scrollToItem(0) }
    }
    // Picking a group (or anything else that leaves the results) empties the search field.
    LaunchedEffect(ui.selectedGroupId) {
        if (!viewModel.isSearching() && searchText.isNotEmpty()) searchText = ""
    }

    /** True when the cursor is on what's on now. */
    fun isAtNow(): Boolean {
        if (focusedChannel == null) return true
        if (column == GuideColumn.CHANNEL) return true
        val b = blockAt(focusedPrograms, cursorMs)
        return now >= b.startMs && now < b.stopMs
    }

    /**
     * Left. On what's on now a tap stays there (with Browse by channel name it goes to the
     * channel name). Holding Left on a catch-up channel goes back into earlier shows; once
     * you're there, each Left steps back.
     */
    fun moveLeft(held: Boolean = false) {
        val ch = focusedChannel ?: return
        val from = if (column == GuideColumn.CHANNEL) now else cursorMs
        val block = blockAt(focusedPrograms, from)
        val atNow = now >= block.startMs && now < block.stopMs
        val earliest = if (ch.catchup != null) {
            floorSlot(now - (ch.catchup.days.coerceAtMost(14) * 24L * 60 * 60 * 1000).coerceAtMost(settings.epgPastHours * 60L * 60 * 1000))
        } else floorSlot(now)
        if (atNow && !held) {
            resetToNow()
            if (settings.browseByChannelName) nameFocus = true
            return
        }
        // At the oldest show (or no catch-up on this channel): a tap goes back to now; holding
        // just stays put.
        if (block.startMs <= earliest || (ch.catchup == null && block.startMs <= now)) {
            if (!held) {
                resetToNow()
                if (settings.browseByChannelName) nameFocus = true
            }
            return
        }
        column = GuideColumn.PROGRAM
        cursorMs = block.startMs - 1
        while (cursorMs < windowStart) windowStart -= SLOT_MS
        // Stepping back onto what's on now: rest there.
        val landed = blockAt(focusedPrograms, cursorMs)
        if (now >= landed.startMs && now < landed.stopMs && ch.catchup == null) resetToNow()
    }

    CompositionLocalProvider(LocalGuideDarkness provides settings.guideInfoBackground) {
    val remoteContext = androidx.compose.ui.platform.LocalContext.current
    val hostActivity = remoteContext as? com.nuvio.tv.MainActivity
    // Where the preview window is (the video view sits there when not full screen).
    var rootBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var previewBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // Guide left alone for 2 minutes while a channel plays in the preview, with the guide itself
    // on screen (not a menu, a dialog or the side menu): back to full screen.
    var lastKeyAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var guideHasFocus by remember { mutableStateOf(false) }
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val idleMinutes = GUIDE_IDLE_FULL_SCREEN_MINUTES
    // Coming back from full screen or closing a dialog starts the wait again.
    if (windowFocused && guideHasFocus && gridFocused && !fullscreen && !guideGearOpen &&
        !visibilityMode && !favoritesMode && !copyPickMode && !reorderActive && !epgUnassignedOnly) {
        focusedChannel?.let { stationChecks(viewModel, it.key, ui.alternatives(it.key)) }
    }
    LaunchedEffect(windowFocused, fullscreen) { lastKeyAt = System.currentTimeMillis() }
    // The ⚙ panel open counts as in use, and never stays up over full screen.
    LaunchedEffect(fullscreen) {
        if (fullscreen) {
            guideGearOpen = false
            guideFiltersOpen = false
        }
    }
    LaunchedEffect(idleMinutes, lastKeyAt, fullscreen, guideHasFocus, windowFocused, playback.channelKey, guideGearOpen) {
        if (idleMinutes <= 0 || fullscreen || guideGearOpen || !guideHasFocus || !windowFocused || playback.channelKey == null) return@LaunchedEffect
        val wait = idleMinutes * 60_000L - (System.currentTimeMillis() - lastKeyAt)
        delay(wait.coerceAtLeast(5_000L))
        if (viewModel.playbackState.value.channelKey == null || viewModel.playbackState.value.error != null) return@LaunchedEffect
        com.nuvio.tv.livetv.model.LiveTvLoadReport.add("Guide left alone for $idleMinutes min: full screen")
        // Same as going full screen yourself: remember where you were, and use the playing
        // channel's group so Up / Down work from it.
        savedSpot = ui.selectedGroupId to focusedChannel?.key
        viewModel.channelByKey(viewModel.playbackState.value.channelKey)?.let { playing ->
            viewModel.groupToShow(playing)?.let { viewModel.selectGroup(it) }
        }
        goFullscreen()
    }
    fun returnToPlaying() {
        savedSpot = ui.selectedGroupId to focusedChannel?.key
        scope.launch {
            viewModel.channelByKey(playback.channelKey)?.let { playing ->
                viewModel.groupToShow(playing)?.let { viewModel.selectGroup(it) }
            }
            goFullscreen()
        }
    }
    RemoteActionHost(
        screen = RemoteScreen.TV_GUIDE,
        enabled = !fullscreen && !fullscreenComing && gridFocused && groupVisibilityList == null &&
            !visibilityMode && !reorderActive && !groupReorderMode && !favoritesMode && !copyPickMode &&
            !copyTargetPicker && copyPickerFor == null && pinGroup == null && menuTarget == null &&
            !guideGearOpen && manualRecordingFor == null && infoTarget == null && !groupPickerOpen &&
            textPrompt == null && groupMenu == null && !epgListsOpen
    ) { action ->
        lastKeyAt = System.currentTimeMillis()
        fun unavailable() = com.nuvio.tv.livetv.record.LiveTvNotice.show(
            remoteContext.getString(com.nuvio.tv.R.string.remote_action_unavailable))
        when (action) {
            RemoteAction.ACTIVATE -> { activate(); true }
            RemoteAction.CHANNEL_MENU -> {
                val channel = focusedChannel
                if (channel == null) unavailable()
                else { menuOnInfo = false; menuTarget = MenuTarget(channel, focusedBlock) }
                true
            }
            RemoteAction.RETURN_FULLSCREEN -> {
                if (playback.channelKey != null) returnToPlaying() else unavailable()
                true
            }
            RemoteAction.SEARCH -> {
                LiveTvSearchBridge.origin.value = LiveTvSearchBridge.GUIDE
                onOpenNuvioSearch()
                true
            }
            RemoteAction.PAGE_UP -> { moveRow(-8); true }
            RemoteAction.PAGE_DOWN -> { moveRow(8); true }
            RemoteAction.LAST_CHANNEL -> {
                val channel = viewModel.previousChannel()
                if (channel == null) com.nuvio.tv.livetv.record.LiveTvNotice.show(
                    remoteContext.getString(com.nuvio.tv.R.string.remote_no_previous_channel))
                else playChannel(channel)
                true
            }
            RemoteAction.TOGGLE_FAVORITE -> {
                val channel = focusedChannel?.takeIf { it.sourceId != com.nuvio.tv.livetv.sports.SportsAddonSource.SOURCE_ID }
                if (channel == null) unavailable()
                else {
                    val was = channel.key in viewModel.userState.value.favorites
                    viewModel.toggleFavorite(channel)
                    com.nuvio.tv.livetv.record.LiveTvNotice.show(remoteContext.getString(
                        if (was) com.nuvio.tv.R.string.remote_favorite_removed else com.nuvio.tv.R.string.remote_favorite_added, channel.name))
                }
                true
            }
            RemoteAction.STOP_PLAYBACK -> {
                if (playback.channelKey != null) stopPlaying() else unavailable()
                true
            }
            RemoteAction.NONE -> true
            else -> false
        }
    }
    FrameMeter("Guide")
    androidx.compose.runtime.CompositionLocalProvider(
        LocalShowDetails provides { key, p -> viewModel.details(key, p) },
        LocalChannelAbout provides { ch, title -> viewModel.channelAbout(ch, title) }
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .guideBackdrop(settings.guideBackdrop)
            .onGloballyPositioned { rootBounds = it.boundsInRoot() }
            .onFocusChanged {
                if (it.hasFocus && !guideHasFocus) lastKeyAt = System.currentTimeMillis()
                guideHasFocus = it.hasFocus
            }
            .onPreviewKeyEvent { e ->
                lastKeyAt = System.currentTimeMillis()
                // Full screen handles its own keys.
                if (fullscreen) return@onPreviewKeyEvent false
                val playingNow = playback.channelKey != null
                // Play/Pause on the remote: straight to full screen on what's playing. Works on
                // every remote.
                if (e.type == KeyEventType.KeyDown && playingNow && e.nativeKeyEvent.repeatCount == 0 &&
                    (e.key == Key.MediaPlayPause || e.key == Key.MediaPlay)
                ) {
                    returnToPlaying()
                    return@onPreviewKeyEvent true
                }
                // Stop on the remote: stops the preview.
                if (e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_STOP) {
                    if (e.type == KeyEventType.KeyDown && playingNow && e.nativeKeyEvent.repeatCount == 0) stopPlaying()
                    return@onPreviewKeyEvent playingNow
                }
                false
            }
    ) {
        // A soft glow in the theme color behind the info panel and preview (fades into the guide).
        if (guideShell && (settings.showProgramDetails || settings.showPreview)) {
            // Stops before the channel rows, so the guide itself keeps the theme's own colors.
            ThemeGlow(settings.guideBackdrop, Modifier.fillMaxWidth().height(if (settings.smallHeader) 150.dp else 220.dp))
        }
        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Launcher safe area: the guide starts under the top bar (the backdrop and glow
                // above stay full-bleed).
                .padding(top = screenTop)
        ) {
            // ---------------------------------------------------------------- header
            // No playlists or no channels yet: nothing to describe or preview, so only the empty
            // state shows.
            if (guideShell) GuideHeader(
                watchLiveModifier = if (heroEntry) Modifier.focusRequester(contentFocus) else Modifier,
                channel = headerChannel,
                channelName = headerChannel?.let(::guideChannelName).orEmpty(),
                englishEvent = headerChannel?.key in presentation.eventLabels ||
                    headerChannel?.key?.let { com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(it) } in presentation.eventLabels,
                block = headerBlock,
                groupName = headerChannel?.group,
                quality = headerChannel?.takeIf { settings.showQualityBadges }?.let { guideChannelQuality(user.channelQuality[it.key], it) },
                languages = remember(headerChannel?.key, headerChannel?.guideLanguage) { headerChannel?.let(::guideChannelLanguages).orEmpty() },
                onPreviewBounds = { previewBounds = it },
                isFavorite = headerChannel?.key?.let { it in user.favorites } == true,
                onWatchLive = { headerChannel?.let(::playChannel) },
                onAudio = { audioOptions = viewModel.playback.audioTracks() },
                onFavorite = { headerChannel?.let(viewModel::toggleFavorite) },
                playlistName = if (settings.showPlaylistInInfo) headerChannel?.sourceId?.let { playlistNames[it] } else null,
                settings = settings,
                now = now,
                showPreview = settings.showPreview,
                // The update's progress is the corner toast's alone (it used to show here too).
                status = null
            )

            // ---------------------------------------------------------------- header row + guide
            ColumnPart { // Its own part of the guide screen (see [BoxPart]).
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Down from the header row: the top channel (with no playlists yet, the empty state's
            // button below, by the usual spatial move).
            val onGuideActionDown = { runCatching { gridFocus.requestFocus() }; Unit }
            val headerDown = Modifier.focusProperties { if (guideShell) down = gridFocus }
            // Paper "Live TV v2 · Guide header": main-group chips, the Group dropdown for every
            // other group, then the channel count, search and the guide actions.
            // No channels yet: no chips or search to offer (the empty state's button is the way on).
            if (!ui.hasSources || guideShell) LiveTvQuickFilterBar(
                groups = ui.groups,
                selectedGroupId = ui.selectedGroupId,
                onSelect = ::selectGuideGroup,
                chipModifier = headerDown,
                // With no preview header above (no playlists yet) the bar is the first row, so it
                // sits on the launcher safe line like every other page's header row.
                modifier = Modifier.padding(
                    start = FranklinLayout.ScreenMarginHorizontal,
                    end = FranklinLayout.ScreenMarginHorizontal,
                    top = if (ui.hasSources) 16.dp else 0.dp,
                    bottom = 8.dp
                ),
                afterChips = {
                    val pickerGroups = remember(ui.groups) { liveTvPickerGroups(ui.groups) }
                    if (pickerGroups.isNotEmpty()) LiveTvGroupPicker(
                        groups = pickerGroups,
                        selectedGroupId = ui.selectedGroupId,
                        showCounts = settings.showGroupCounts,
                        expanded = groupPickerOpen,
                        onExpandedChange = { groupPickerOpen = it },
                        onSelect = ::selectGuideGroup,
                        onGroupMenu = { groupMenu = it },
                        modifier = Modifier.focusRequester(groupPickerFocus).then(headerDown)
                    )
                }
            ) {
                if (channels.isNotEmpty()) {
                    androidx.tv.material3.Text(
                        "${channels.size} CH",
                        style = FranklinTheme.typography.monoTag,
                        color = FranklinTheme.colors.onSurfaceMuted
                    )
                    Spacer(Modifier.width(4.dp))
                }
                // No playlists yet: shown, but there is nothing to search.
                GuideSearchField(
                    value = searchText,
                    onValueChange = ::updateSearch,
                    onDone = onGuideActionDown,
                    modifier = headerDown,
                    enabled = ui.hasSources
                )
                GuideMultiviewButton(onOpen = onOpenMultiview, onDown = onGuideActionDown)
                GuideRecordingsButton(onOpen = onOpenRecordings, onDown = onGuideActionDown)
                GuideGearButton(Modifier.focusRequester(guideGearFocus), onOpen = { guideGearOpen = true }, onDown = onGuideActionDown)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = FranklinLayout.ScreenMarginHorizontal)
            ) {
                RowPart { // Its own part of the guide screen (see [BoxPart]).
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // ---------------------------------------------------------------- time ruler
                    val dayLabels = rememberGuideDayLabels()
                    val channelColWidth = channelColumnWidth(settings)
                    val programAreaWidth: Dp? = if (gridWidthPx <= 0) null
                        else with(androidx.compose.ui.platform.LocalDensity.current) { gridWidthPx.toDp() } - channelColWidth
                    // Tight rows so at least 8 channels fit even with the info panel and preview on.
                    val rowHeight = guideRowHeight(settings)
                    // No playlists: no times to show, only the empty state (as on Calendar).
                    if (guideShell) Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp * guideScale(settings).coerceAtLeast(1f))
                            .padding(end = FranklinLayout.ScreenMarginHorizontal, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Date and time above the channels (like TiviMate), or the Unassigned filter.
                        Row(Modifier.width(channelColWidth).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiveText(
                                if (epgUnassignedOnly) "Unassigned channels" else dayLabels.label(windowStart, now),
                                color = NuvioTheme.colors.TextPrimary,
                                size = (12f * guideScale(settings)).sp,
                                weight = FontWeight.Bold,
                                maxLines = 1
                            )
                            // Channel filters on: a small reminder, so filtered-out channels don't look missing.
                            if (!epgUnassignedOnly && channelFilters.active) {
                                Spacer(Modifier.width(6.dp))
                                GuideFilteredTag(channelFilters, guideScale(settings), Modifier.weight(1f, fill = false))
                            }
                        }
                        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            val w = maxWidth
                            // The next day starts in view: a tag at midnight ("Tomorrow · Fri").
                            val midnight = nextMidnight(windowStart)
                            val showMidnight = midnight < windowStart + guideWindowMs(settings)
                            for (i in 0 until (guideWindowMs(settings) / SLOT_MS).toInt()) {
                                val t = windowStart + i * SLOT_MS
                                if (showMidnight && t == midnight) continue
                                LiveText(
                                    text = dayLabels.dayClock(t, now, settings.use24HourClock),
                                    modifier = Modifier
                                        .offset(x = w * (i * SLOT_MS / guideWindowMs(settings).toFloat()))
                                        .align(Alignment.CenterStart)
                                        .padding(start = 6.dp),
                                    color = NuvioTheme.colors.TextSecondary,
                                    size = (12f * guideScale(settings)).sp
                                )
                            }
                            // The current time at the right end (past the last time label).
                            LiveText(
                                formatClock(now, settings.use24HourClock),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(guideSurface())
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                color = NuvioTheme.colors.TextPrimary,
                                size = (13f * guideScale(settings)).sp,
                                weight = FontWeight.Bold
                            )
                            if (showMidnight) {
                                LiveTag(
                                    dayLabels.midnightBadge(midnight, now),
                                    NuvioTheme.colors.FocusBackground,
                                    NuvioTheme.colors.FocusRing,
                                    Modifier
                                        .offset(x = w * ((midnight - windowStart) / guideWindowMs(settings).toFloat()) + 4.dp)
                                        .align(Alignment.CenterStart)
                                )
                            }
                        }
                    }

                    // ---------------------------------------------------------------- grid
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            // The rows run to the screen's bottom edge (Paper: no margin under the guide).
                            .padding(end = FranklinLayout.ScreenMarginHorizontal)
                            .focusRequester(gridFocus)
                            .then(if (heroEntry) Modifier else Modifier.focusRequester(contentFocus))
                            .onFocusChanged {
                                gridFocused = it.hasFocus || it.isFocused
                            }
                            .onPreviewKeyEvent { event ->
                                val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                                // Nothing listed (an empty group or search): the arrows aren't kept
                                // here, where there's nothing to move to. Up goes to the header row,
                                // the others move on as usual, so the highlight never gets stuck.
                                if (channels.isEmpty() && !reorderActive && !visibilityMode && !favoritesMode && !copyPickMode &&
                                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown ||
                                        event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                                ) {
                                    if (event.key == Key.DirectionUp && event.type == KeyEventType.KeyDown) {
                                        if (runCatching { groupPickerFocus.requestFocus() }.isFailure) runCatching { guideGearFocus.requestFocus() }
                                        return@onPreviewKeyEvent true
                                    }
                                    return@onPreviewKeyEvent false
                                }
                                if (reorderActive) {
                                    // A channel picked up: Up/Down moves it, OK puts it down (still
                                    // reordering, so another can be picked). Nothing picked: Up/Down
                                    // moves the highlight, OK picks that channel up. Back saves it all.
                                    fun scrollTo(target: Int) {
                                        // After the list has been redrawn in its new order: the list
                                        // keeps its place by channel, so scrolling straight away was
                                        // undone and a channel moved past the top went off screen.
                                        scope.launch {
                                            androidx.compose.runtime.withFrameNanos { }
                                            androidx.compose.runtime.withFrameNanos { }
                                            ensureRowVisible(target)
                                        }
                                    }
                                    if (event.type == KeyEventType.KeyDown) {
                                        val picked = reorderKey
                                        val from = if (picked != null) reorderList.indexOfFirst { it.key == picked } else row
                                        fun moveTo(to: Int) {
                                            if (from < 0 || to !in reorderList.indices || to == from) return
                                            if (picked != null) reorderList = reorderList.toMutableList().apply { add(to, removeAt(from)) }
                                            row = to
                                            if (picked != null) scrollTo(to) else ensureRowVisible(to)
                                        }
                                        when {
                                            event.key == Key.DirectionUp -> moveTo(from - 1)
                                            event.key == Key.DirectionDown -> moveTo(from + 1)
                                            event.key == Key.PageUp || event.key == Key.ChannelUp -> moveTo((from - 8).coerceAtLeast(0))
                                            event.key == Key.PageDown || event.key == Key.ChannelDown -> moveTo((from + 8).coerceAtMost(reorderList.lastIndex))
                                            event.key == Key.Back && event.nativeKeyEvent.repeatCount == 0 -> finishReorder()
                                        }
                                    } else if (isOk && event.type == KeyEventType.KeyUp) {
                                        reorderKey = if (reorderKey != null) null else reorderList.getOrNull(row)?.key
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                if (visibilityMode) {
                                    // OK: show/hide · Left: hide all · Right: show all · Back: save and return
                                    val down = event.type == KeyEventType.KeyDown
                                    when {
                                        isOk && event.type == KeyEventType.KeyUp -> {
                                            channels.getOrNull(row)?.let { ch ->
                                                pendingHidden = if (ch.key in pendingHidden) pendingHidden - ch.key else pendingHidden + ch.key
                                            }
                                        }
                                        !down -> Unit
                                        event.key == Key.DirectionUp -> moveRow(-1)
                                        event.key == Key.DirectionDown -> moveRow(1)
                                        event.key == Key.PageUp || event.key == Key.ChannelUp -> moveRow(-8)
                                        event.key == Key.PageDown || event.key == Key.ChannelDown -> moveRow(8)
                                        event.key == Key.DirectionLeft -> bulkVisibility = BulkVisibility.HIDE_CHANNELS
                                        event.key == Key.DirectionRight -> bulkVisibility = BulkVisibility.SHOW_CHANNELS
                                        event.key == Key.Back -> finishChannelVisibility()
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                if (copyPickMode) {
                                    // OK: pick or unpick · Left: none · Right: all · Back: choose the group
                                    val down = event.type == KeyEventType.KeyDown
                                    when {
                                        isOk && event.type == KeyEventType.KeyUp -> {
                                            channels.getOrNull(row)?.let { ch ->
                                                copyPicked = if (ch.key in copyPicked) copyPicked - ch.key else copyPicked + ch.key
                                            }
                                        }
                                        !down -> Unit
                                        event.key == Key.DirectionUp -> moveRow(-1)
                                        event.key == Key.DirectionDown -> moveRow(1)
                                        event.key == Key.PageUp || event.key == Key.ChannelUp -> moveRow(-8)
                                        event.key == Key.PageDown || event.key == Key.ChannelDown -> moveRow(8)
                                        event.key == Key.DirectionLeft -> copyPicked = emptySet()
                                        event.key == Key.DirectionRight -> copyPicked = channels.map { it.key }.toSet()
                                        event.key == Key.Back -> finishCopyPick()
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                if (favoritesMode) {
                                    // OK: add or remove · Left: none · Right: all · Back: save and return
                                    val down = event.type == KeyEventType.KeyDown
                                    when {
                                        isOk && event.type == KeyEventType.KeyUp -> {
                                            channels.getOrNull(row)?.let { ch ->
                                                pendingFavorites = if (ch.key in pendingFavorites) pendingFavorites - ch.key else pendingFavorites + ch.key
                                            }
                                        }
                                        !down -> Unit
                                        event.key == Key.DirectionUp -> moveRow(-1)
                                        event.key == Key.DirectionDown -> moveRow(1)
                                        event.key == Key.PageUp || event.key == Key.ChannelUp -> moveRow(-8)
                                        event.key == Key.PageDown || event.key == Key.ChannelDown -> moveRow(8)
                                        event.key == Key.DirectionLeft -> pendingFavorites = pendingFavorites - channels.map { it.key }.toSet()
                                        event.key == Key.DirectionRight -> pendingFavorites = pendingFavorites + channels.map { it.key }
                                        event.key == Key.Back -> finishFavorites()
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                // Change Logo open: Right goes into the panel for the highlighted channel.
                                if (logoPickerFor != null && event.key == Key.DirectionRight) {
                                    if (event.type == KeyEventType.KeyDown) {
                                        focusedChannel?.let { logoPickerFor = it }
                                        logoPanelFocusTick++
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                // Assign EPG open: Right goes into the panel for the highlighted channel.
                                if (epgPickerFor != null && event.key == Key.DirectionRight) {
                                    if (event.type == KeyEventType.KeyDown) {
                                        focusedChannel?.let { epgPickerFor = it }
                                        epgPanelFocusTick++
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                // Remember Up/Down presses: some remotes (clickable rings, e.g. on some
                                // JVC Google TVs) also send OK with them, which would play the
                                // highlighted channel while just scrolling.
                                if (event.type == KeyEventType.KeyDown &&
                                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown)
                                ) lastVerticalAt = event.nativeKeyEvent.eventTime
                                if (isOk && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                                    okDuringScroll = event.nativeKeyEvent.eventTime - lastVerticalAt < OK_WITH_ARROW_MS
                                }
                                if (isOk && okDuringScroll) {
                                    // Part of an Up/Down press: ignore this OK entirely.
                                    if (event.type == KeyEventType.KeyUp) okDuringScroll = false
                                    return@onPreviewKeyEvent true
                                }
                                if (isOk) {
                                    fun openMenu() {
                                        longPressFired = true
                                        focusedChannel?.let { menuOnInfo = false; menuTarget = MenuTarget(it, focusedBlock) }
                                    }
                                    if (event.type == KeyEventType.KeyDown) {
                                        if (event.nativeKeyEvent.repeatCount == 0) {
                                            // A new press: forget a long press whose release went to a dialog.
                                            longPressFired = false
                                            // Long press by time held, not only by repeats: some remotes
                                            // (HDMI-CEC TV remotes, e.g. Samsung on a Shield) never repeat.
                                            okHoldJob?.cancel()
                                            okHoldJob = scope.launch {
                                                delay(LONG_PRESS_MS)
                                                if (!longPressFired) openMenu()
                                            }
                                        } else if (!longPressFired) {
                                            okHoldJob?.cancel()
                                            openMenu()
                                        }
                                        return@onPreviewKeyEvent true
                                    }
                                    if (event.type == KeyEventType.KeyUp) {
                                        okHoldJob?.cancel()
                                        val heldMs = event.nativeKeyEvent.eventTime - event.nativeKeyEvent.downTime
                                        when {
                                            longPressFired -> longPressFired = false
                                            heldMs >= LONG_PRESS_MS -> { openMenu(); longPressFired = false }
                                            else -> activate()
                                        }
                                        return@onPreviewKeyEvent true
                                    }
                                }
                                // Left, TiviMate style: holding Left goes back into earlier shows
                                // (catch-up). A tap on what's on now is acted on when the button is
                                // let go, so a hold never counts as a tap first. On the channel name
                                // (Browse by channel name) Left has nowhere to go; Right steps into
                                // the shows.
                                if (nameFocus && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)) {
                                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 &&
                                        event.key == Key.DirectionRight
                                    ) { nameFocus = false; resetToNow() }
                                    return@onPreviewKeyEvent true
                                }
                                if (event.key == Key.DirectionLeft) {
                                    val held = event.nativeKeyEvent.repeatCount >= 1 || event.nativeKeyEvent.isLongPress
                                    if (event.type == KeyEventType.KeyDown) {
                                        if (!held && isAtNow()) {
                                            leftTapPending = true
                                        } else if (held && event.nativeKeyEvent.eventTime - lastHeldLeftAt < HELD_STEP_MS) {
                                            // Holding Left: step back at a readable pace (about 6
                                            // shows a second), not every repeat the remote sends.
                                        } else {
                                            if (held) lastHeldLeftAt = event.nativeKeyEvent.eventTime
                                            leftTapPending = false
                                            moveLeft(held)
                                        }
                                    } else if (event.type == KeyEventType.KeyUp && leftTapPending) {
                                        leftTapPending = false
                                        moveLeft(held = false)
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val code = event.nativeKeyEvent.keyCode
                                when {
                                    event.key == Key.DirectionUp -> {
                                        // Up from the first channel: the header row above (groups,
                                        // search, guide actions), then the Watch Live buttons, then
                                        // the top bar, by the usual spatial move. A held Up that
                                        // scrolls to the top stops there instead of leaving the list.
                                        if (row == 0 && !visibilityMode) {
                                            // Onto the Group pill: landing on the search field would open the keyboard.
                                            if (event.nativeKeyEvent.repeatCount == 0 && runCatching { groupPickerFocus.requestFocus() }.isFailure) {
                                                guideFocusManager.moveFocus(FocusDirection.Up)
                                            }
                                        } else moveRow(-1)
                                        true
                                    }
                                    event.key == Key.DirectionDown -> { moveRow(1); true }
                                    event.key == Key.PageUp || event.key == Key.ChannelUp -> { moveRow(-8); true }
                                    event.key == Key.PageDown || event.key == Key.ChannelDown -> { moveRow(8); true }
                                    event.key == Key.DirectionRight -> { moveRight(); true }
                                    event.key == Key.MediaFastForward -> { repeat(4) { moveRight() }; true }
                                    event.key == Key.MediaRewind -> { repeat(4) { moveLeft(held = true) }; true }
                                    event.key == Key.Menu || event.key == Key.Info -> {
                                        focusedChannel?.let { menuOnInfo = false; menuTarget = MenuTarget(it, focusedBlock) }
                                        true
                                    }
                                            event.key == Key.Search -> { LiveTvSearchBridge.origin.value = LiveTvSearchBridge.GUIDE; onOpenNuvioSearch(); true }
                                    code in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> {
                                        if (numberBuffer.length < 5) numberBuffer += (code - android.view.KeyEvent.KEYCODE_0).toString()
                                        true
                                    }
                                    code == android.view.KeyEvent.KEYCODE_LAST_CHANNEL -> {
                                        viewModel.previousChannel()?.let { playChannel(it) }
                                        true
                                    }
                                    else -> false
                                }
                            }
                            // No playlists or no channels yet: the empty state's button takes focus
                            // instead (the grid has nothing to highlight).
                            .then(if (guideShell) Modifier.focusable() else Modifier)
                    ) {
                        when {
                            !ui.hasSources -> FranklinEmptyState(
                                title = "No playlists yet",
                                message = "Add an M3U playlist, Xtream login or XMLTV guide to see your channels here.",
                                icon = FranklinHugeIcons.LiveTv,
                                actionLabel = "Open Live TV settings",
                                onAction = onOpenSettings,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Playlists, but no channel read yet: what's happening is in the corner
                            // toast; this says what to expect, with the way to the settings.
                            // Still reading them: the design system's rounded loader and one short
                            // line (Paper "Live TV v3 · Guide (loading)"); the progress itself is the
                            // corner toast's.
                            !hasAnyChannels && status.loading -> GuideLoading("Getting your channels")
                            !hasAnyChannels -> FranklinEmptyState(
                                title = "No channels yet",
                                message = "Your playlists didn't bring any channels. Check them in Live TV settings, or update them again.",
                                icon = FranklinHugeIcons.LiveTv,
                                actionLabel = "Open Live TV settings",
                                onAction = onOpenSettings,
                                modifier = Modifier.fillMaxSize()
                            )
                            channels.isEmpty() && status.loading -> GuideLoading("Getting your channels")
                            channels.isEmpty() && channelFilters.active -> EmptyGuideMessage(
                                title = guideFilterMessage(channelFilters, filterCoverage),
                                body = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.livetv_guide_filter_empty_help),
                                action = null
                            )
                            channels.isEmpty() && ui.selectedGroupId == ChannelGroup.SEARCH -> EmptyGuideMessage(
                                title = "No channels match \"${ui.searchQuery.trim()}\"",
                                body = "Try another name or a channel number.",
                                action = null
                            )
                            channels.isEmpty() -> EmptyGuideMessage(
                                title = "No channels in this group",
                                body = "Pick another group above.",
                                action = null
                            )
                            else -> {
                                val numberDigits = remember(channels) { channels.maxOfOrNull { it.number.toString().length }?.coerceAtLeast(1) ?: 1 }
                                // The channel list can only ever rest on a whole row: the part of the
                                // screen that is left over after the last whole row is added as empty
                                // space at the end, so at the bottom of a group the list no longer
                                // stops part-way between rows.
                                val gridDensity = androidx.compose.ui.platform.LocalDensity.current
                                val endPadding = with(gridDensity) {
                                    val pitch = rowHeight.toPx()
                                    val left = if (pitch > 0f && gridHeightPx > 0) gridHeightPx % pitch else 0f
                                    if (left < 1f || pitch - left < 1f) 0.dp else left.toDp()
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize().onSizeChanged {
                                        if (it.width != gridWidthPx) gridWidthPx = it.width
                                        if (it.height != gridHeightPx) gridHeightPx = it.height
                                    },
                                    contentPadding = PaddingValues(bottom = endPadding),
                                    userScrollEnabled = false
                                ) {
                                    itemsIndexed(channels, key = { _, c -> c.key }) { index, ch ->
                                        androidx.compose.runtime.CompositionLocalProvider(LocalGuideScale provides guideScale(settings)) { GuideRow(
                                            channel = ch,
                                            channelName = guideChannelName(ch),
                                            englishEvent = ch.key in presentation.eventLabels ||
                                                com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key) in presentation.eventLabels,
                                            programs = rememberGuidePrograms(ch, (displayPrograms[ch.key] ?: programs[ch.key]).orEmpty(), now, settings.epgPastHours),
                                            settings = settings,
                                            rowHeight = rowHeight,
                                            channelColWidth = channelColWidth,
                                            numberDigits = numberDigits,
                                            windowStart = windowStart,
                                            now = now,
                                            isFavorite = if (favoritesMode) ch.key in pendingFavorites else ch.key in user.favorites,
                                            // Preview window off: nothing plays behind the guide, so mark the channel last watched.
                                            isPlaying = ch.key == ui.rowKey(playback.channelKey ?: if (!settings.showPreview) user.lastChannelKey else null),
                                            focusColumn = if (index == row && (gridFocused || epgPickerFor != null || logoPickerFor != null) && !nameFocus && !reorderActive) column else null,
                                            focusedBlock = if (index == row) focusedBlock else null,
                                            visible = if (visibilityMode) ch.key !in pendingHidden else null,
                                            picked = if (copyPickMode) ch.key in copyPicked else null,
                                            onToggleVisibility = if (visibilityMode) ({
                                                row = index
                                                pendingHidden = if (ch.key in pendingHidden) pendingHidden - ch.key else pendingHidden + ch.key
                                                runCatching { gridFocus.requestFocus() }
                                            }) else null,
                                            moving = reorderKey == ch.key,
                                            reorderMode = reorderActive,
                                            nameFocused = (index == row && gridFocused && nameFocus) ||
                                                (reorderActive && reorderKey == null && index == row),
                                            quality = if (settings.showQualityBadges) guideChannelQuality(user.channelQuality[ch.key], ch)
                                                ?: user.channelQuality[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)] else null,
                                            reminderStarts = (reminderStartsByChannel[ch.key]
                                                ?: reminderStartsByChannel[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)]).orEmpty(),
                                            recordingSpan = recordingUntil[ch.key]
                                                ?: recordingUntil[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)],
                                            scheduledStarts = (scheduledStarts[ch.key]
                                                ?: scheduledStarts[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)]).orEmpty(),
                                            programAreaWidth = programAreaWidth
                                        ) }
                                    }
                                }
                                // "Now" line across the program area (can be hidden in settings).
                                if (settings.showNowLine && now in windowStart until windowStart + guideWindowMs(settings)) {
                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(start = channelColWidth)
                                    ) {
                                        val x = maxWidth * ((now - windowStart) / guideWindowMs(settings).toFloat())
                                        Box(
                                            modifier = Modifier
                                                .offset(x = x)
                                                .width(2.dp)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(NuvioTheme.colors.Secondary.copy(alpha = 0.9f))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .offset(x = x - 4.dp)
                                                .size(10.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(NuvioTheme.colors.Secondary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
                }
            }
            }
        }
        }

        // Loading status in the top corner (the clock now sits above the channel list).
        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        // ---------------------------------------------------------------- the video
        // One video view for the preview window and full screen: it just changes size. Drawn
        // right after the guide itself, so menus and panels (Assign EPG, channel menu…) cover
        // it instead of the video showing through them.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val pb = previewBounds
        val rb = rootBounds
        val videoModifier = when {
            fullscreen -> Modifier.fillMaxSize()
            pb != null && rb != null && pb.width > 1f -> with(density) {
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset((pb.left - rb.left).toInt(), (pb.top - rb.top).toInt()) }
                    .size(pb.width.toDp(), pb.height.toDp())
            }
            // Preview hidden: keep the view (so nothing has to be rebuilt), out of sight.
            else -> Modifier.size(1.dp)
        }
        // Full screen: black behind the picture, so channels that don't fill the screen (other
        // shapes, 4:3) show black bars instead of the guide underneath.
        if (fullscreen) Box(Modifier.fillMaxSize().background(Color.Black))
        val shapes by viewModel.pictureShapes.collectAsStateWithLifecycle()
        val pictureShapeNow = viewModel.pictureShapeOf(playback.channelKey)
        LivePlayerSurface(
            player = viewModel.playback.player,
            subtitleAppearance = settings.subtitleAppearance,
            useSurfaceView = true,
            modifier = videoModifier,
            onAttached = { viewModel.playback.onSurfaceAttached() },
            aspectMode = if (fullscreen) aspectModeOf(settings.aspectMode) else null,
            pictureShape = pictureShapeNow
        )
        // Rounded corners for the preview. The video surface can't be clipped to a rounded
        // shape on most TVs, so its four corners are painted over in exactly what's behind
        // them (the background and the theme glow), which looks the same.
        if (!fullscreen && pb != null && rb != null && pb.width > 1f) {
            val backdropResolved = resolveBackdrop(settings.guideBackdrop)
            val accent = NuvioTheme.colors.Secondary
            val glowTop = NuvioTheme.colors.BackgroundElevated
            val showGlow = settings.showProgramDetails || settings.showPreview
            val glowH = with(density) { (if (settings.smallHeader) 150.dp else 220.dp).toPx() }
            val corner = with(density) { PreviewCorner.toPx() }
            val left = pb.left - rb.left
            val top = pb.top - rb.top
            val rootW = rb.width
            with(density) {
                androidx.compose.foundation.Canvas(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()) }
                        .size(pb.width.toDp(), pb.height.toDp())
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                ) {
                    // Exactly what's behind the window: the guide's freeform backdrop.
                    translate(-left, -top) {
                        drawGuideBackdrop(backdropResolved, rootW, rb.height)
                        if (showGlow) drawThemeGlow(accent, glowTop, rootW, glowH, backdropResolved)
                    }
                    // Cut the rounded window back out, leaving only the corners.
                    drawRoundRect(
                        color = Color.Black,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
                        blendMode = androidx.compose.ui.graphics.BlendMode.Clear
                    )
                }
            }
        }
        // The preview's own messages, drawn over the video.
        if (!fullscreen && pb != null && rb != null && pb.width > 1f) {
            val showLoading = rememberDelayedTrue(playback.isBuffering && playback.error == null, 1_200)
            val recStarting by viewModel.playback.recordingStarting.collectAsStateWithLifecycle()
            val text = when {
                playback.channelKey == null -> "Press OK on a channel to preview"
                playback.error != null -> null // shown with its reason below
                recStarting -> "Starting the recording…"
                else -> null
            }
            // Paper "Live PiP Preview": the channel number and LIVE at the top, "Live Preview" with
            // the time left and how far through the show is at the bottom (only with listings),
            // over a soft scrim; the faint edge goes on top of the video so it's visible.
            val previewChannel = remember(playback.channelKey, channels) {
                playback.channelKey?.let { k -> channels.firstOrNull { it.key == k } }
            }
            val previewShow = remember(previewChannel?.key, displayPrograms, programs, now / 60_000L) {
                previewChannel?.let { ch ->
                    (displayPrograms[ch.key] ?: programs[ch.key]).orEmpty()
                        .firstOrNull { now >= it.startMs && now < it.stopMs && it.channelNameSchedule == null }
                }
            }
            val playingLive = previewChannel != null && playback.error == null && playback.catchupTitle == null
            with(density) {
                Box(
                    modifier = Modifier
                        .offset { androidx.compose.ui.unit.IntOffset((pb.left - rb.left).toInt(), (pb.top - rb.top).toInt()) }
                        .size(pb.width.toDp(), pb.height.toDp())
                        .clip(RoundedCornerShape(PreviewCorner))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(PreviewCorner)),
                    contentAlignment = Alignment.Center
                ) {
                    if (playingLive && !showLoading) PreviewLabels(
                        channel = previewChannel!!,
                        show = previewShow,
                        now = now,
                        showNumber = settings.showChannelNumbers
                    )
                    text?.let { LiveText(it, color = NuvioTheme.colors.TextSecondary, size = 14.sp) }
                    // Starting the channel: the design system's rounded loader, not a "Loading…" line.
                    if (text == null && showLoading) com.nuvio.tv.ui.components.LoadingIndicator(Modifier.size(36.dp))
                    playback.error?.let { PlayerStatusMessage("Reconnecting…", it, compact = true) }
                    playback.catchupTitle?.let {
                        LiveText(
                            "ARCHIVE · $it",
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            color = Color.White, size = 11.sp
                        )
                    }
                }
            }
        }
        }
        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        // (The update's progress used to show here too, above the top bar: it's in the corner toast.)

        // Manage visibility / Reorder groups (from a group's menu): the groups in a panel on
        // the left, with the keys for it in the corner.
        if (groupVisibilityList != null || groupReorderMode) {
            CompositionLocalProvider(LocalGuideScale provides guideScale(settings)) {
                GroupManagePanel(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = FranklinLayout.ScreenMarginHorizontal, top = screenTop, bottom = FranklinLayout.ScreenMarginBottom),
                    // A channel row's height minus its 2dp above and below.
                    tileHeight = guideRowHeight(settings) - 4.dp,
                    groups = when {
                        groupVisibilityList != null -> groupVisibilityList!!
                        else -> ui.groups.filter { it.special && it.id != ChannelGroup.SEARCH } + groupWorking.map { g ->
                            if (g.id in groupTicked) g.copy(title = "✓  " + g.title) else g
                        }
                    },
                    hiddenPending = if (groupVisibilityList != null) groupHiddenPending else null,
                    onToggleGroupVisible = { id ->
                        groupHiddenPending = if (id in groupHiddenPending) groupHiddenPending - id else groupHiddenPending + id
                    },
                    onHideAllGroups = { bulkVisibility = BulkVisibility.HIDE_GROUPS },
                    onShowAllGroups = { bulkVisibility = BulkVisibility.SHOW_GROUPS },
                    onVisibilityFocus = { groupVisibilityFocus = it },
                    jumpTo = groupJump,
                    onJumped = { groupJump = null },
                    onVisibilityDone = ::finishGroupVisibility,
                    reorderingId = groupReorderId,
                    reorderMode = groupReorderMode,
                    reorderFocusId = groupReorderFocus,
                    onReorderOk = { id ->
                        // OK: pick the group up to move it, or put it down.
                        if (groupReorderId != null) { groupReorderFocus = groupReorderId; groupReorderId = null }
                        else { groupTicked = emptySet(); groupReorderId = id }
                    },
                    onReorderTick = { id ->
                        // Hold OK: tick it (or untick), to move several at once.
                        groupReorderId?.let { groupReorderFocus = it }
                        groupReorderId = null
                        groupTicked = if (id in groupTicked) groupTicked - id else groupTicked + id
                        groupReorderFocus = id
                    },
                    onReorderEnds = { toTop, focusedId ->
                        // Left: straight to the top. Right: straight to the bottom. The ticked
                        // groups (in their order), else the one in hand, else the highlighted one.
                        val ids = groupTicked.ifEmpty { setOfNotNull(groupReorderId ?: focusedId) }
                        val moving = groupWorking.filter { it.id in ids }
                        if (moving.isNotEmpty()) {
                            val rest = groupWorking.filter { it.id !in ids }
                            groupWorking = if (toTop) moving + rest else rest + moving
                            val lead = moving.first().id
                            if (groupReorderId == null) groupReorderFocus = lead
                            groupTicked = emptySet()
                            scope.launch {
                                val index = ui.groups.count { it.special && it.id != ChannelGroup.SEARCH } + groupWorking.indexOfFirst { it.id == lead }
                                runCatching { groupsListState.scrollToItem((index - 3).coerceAtLeast(0)) }
                                androidx.compose.runtime.withFrameNanos { }
                                runCatching { groupsFocus.requestFocus() }
                            }
                        }
                    },
                    onReorderMove = { delta ->
                        val from = groupWorking.indexOfFirst { it.id == groupReorderId }
                        val to = from + delta
                        if (from >= 0 && to in groupWorking.indices) {
                            groupWorking = groupWorking.toMutableList().apply { add(to, removeAt(from)) }
                            scope.launch {
                                val index = ui.groups.count { it.special && it.id != ChannelGroup.SEARCH } + to
                                runCatching { groupsListState.scrollToItem((index - 3).coerceAtLeast(0)) }
                            }
                        }
                    },
                    onReorderDone = {
                        viewModel.saveGroupOrder(groupWorking.map { it.id })
                        groupReorderId = null
                        groupReorderMode = false
                        groupTicked = emptySet()
                        groupReorderFocus = null
                        focusGroupPicker()
                    },
                    selectedId = ui.selectedGroupId,
                    showCounts = settings.showGroupCounts,
                    listState = groupsListState,
                    focusRequester = groupsFocus
                )
            }
        }
        if (groupVisibilityList != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Manage group visibility", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                LiveText("OK: show or hide group", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Left: hide all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Right: show all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Back: save and return", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }
        if (groupReorderMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Reorder groups", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                val hint: @Composable (String) -> Unit = { LiveText(it, color = NuvioTheme.colors.TextSecondary, size = 13.sp) }
                when {
                    groupTicked.isNotEmpty() -> {
                        hint("${groupTicked.size} selected")
                        hint("Left / Right: move them to the top / bottom")
                        hint("Hold OK: select or unselect another")
                    }
                    groupReorderId != null -> {
                        hint("Up / Down: move the group")
                        hint("Left / Right: straight to the top / bottom")
                        hint("OK: put it down")
                    }
                    else -> {
                        hint("Up / Down: choose a group")
                        hint("OK: pick it up to move")
                        hint("Left / Right: send it to the top / bottom")
                        hint("Hold OK: select several to move together")
                    }
                }
                hint("Back: save")
            }
        }
        if (reorderActive) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Reorder channels", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                if (reorderKey != null) {
                    LiveText("Up / Down: move the channel", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                    LiveText("CH+ / CH−: move 8 places", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                    LiveText("OK: place it here", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                } else {
                    LiveText("Up / Down: choose a channel", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                    LiveText("OK: select it to move", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                }
                LiveText("Back: save and finish", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }
        if (copyPickMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Copy channels to a group", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                LiveText("${copyPicked.size} of ${copyPickChannels.size} picked", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("OK: pick or unpick", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Left: pick none", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Right: pick all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText(if (copyPicked.isEmpty()) "Back: cancel" else "Back: choose the group", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }
        if (favoritesMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Pick favorites", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                LiveText("${favoritesChannels.count { it.key in pendingFavorites }} of ${favoritesChannels.size} picked", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("OK: add or remove ★", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Left: remove all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Right: add all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Back: save and return", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }
        if (visibilityMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .glass(guideInfoGlass(settings.guideInfoBackground), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                LiveText("Manage visibility", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                LiveText("OK: show or hide channel", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Left: hide all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Right: show all", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                LiveText("Back: save and return", color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }

        // ---------------------------------------------------------------- Change EPG panel
        epgPickerFor?.let { ch ->
            val closePanel = {
                epgPickerFor = null
                viewModel.commitEpgChanges() // the guide updates once, with all your changes
                scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                Unit
            }
            BackHandler { closePanel() }
            // The guides' channel lists, if they weren't saved from last time.
            LaunchedEffect(Unit) { viewModel.ensureEpgLists() }
            // Moving through the channels with the panel open: the panel follows.
            val fc = focusedChannel
            LaunchedEffect(fc?.key, gridFocused) {
                if (gridFocused && fc != null && fc.key != ch.key) epgPickerFor = fc
            }
            // Only the guides switched on for this channel's playlist (its Guides settings).
            val chSources = remember(epgSources, ch.sourceId) {
                epgSources.filter { it.playlistIds == null || ch.sourceId in it.playlistIds }
            }
            EpgSidePanel(
                channel = ch,
                sources = chSources,
                // This spot's own guide when it has one, otherwise the original's.
                current = user.epgOverrides[ch.key]
                    ?: user.epgOverrides[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)],
                automatic = epgAutoMatches[ch.key]
                    ?: epgAutoMatches[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(ch.key)],
                loading = status.loading || epgListsLoading,
                statusMessage = status.message.takeIf { status.loading && !status.silent }
                    ?: "Reading the guides' channel lists…".takeIf { epgListsLoading },
                unassignedOnly = epgUnassignedOnly,
                onToggleUnassigned = { epgUnassignedOnly = !epgUnassignedOnly },
                onFullScan = { viewModel.fullEpgScan() },
                modifier = Modifier.align(Alignment.CenterEnd),
                // Assign, then back to the channel list with the panel still open: move to the
                // next channel and press Right to assign it too. Back closes the panel.
                onPick = { src, entry ->
                    viewModel.setChannelEpg(ch, src.sourceId, entry.id)
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                onUnassign = {
                    viewModel.unassignChannelEpg(ch)
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                onLeft = { runCatching { gridFocus.requestFocus() } },
                focusTick = epgPanelFocusTick
            )
        }

        // ---------------------------------------------------------------- Change Logo panel
        logoPickerFor?.let { picked ->
            val closeLogoPanel = {
                logoPickerFor = null
                scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                Unit
            }
            BackHandler { closeLogoPanel() }
            // Moving through the channels with the panel open: the panel follows.
            val fcLogo = focusedChannel
            LaunchedEffect(fcLogo?.key, gridFocused) {
                if (gridFocused && fcLogo != null && fcLogo.key != picked.key) logoPickerFor = fcLogo
            }
            // The channel as shown now (so a new pick shows straight away in the panel).
            val shown by viewModel.displayChannels.collectAsStateWithLifecycle()
            val ch = ui.channels.firstOrNull { it.key == picked.key }
                ?: shown.firstOrNull { it.key == picked.key } ?: picked
            LogoSidePanel(
                channel = ch,
                viewModel = viewModel,
                modifier = Modifier.align(Alignment.CenterEnd),
                onDone = closeLogoPanel,
                onLeft = { runCatching { gridFocus.requestFocus() } },
                focusTick = logoPanelFocusTick
            )
        }
        }

        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        // ---------------------------------------------------------------- dialogs
        manualRecordingFor?.let { ch ->
            com.nuvio.tv.livetv.record.ManualRecordingDialog(
                channel = ch,
                use24h = settings.use24HourClock,
                onSchedule = { title, start, stop, days ->
                    manualRecordingFor = null
                    com.nuvio.tv.livetv.record.LiveTvNotice.show(viewModel.scheduler.addManual(ch, title, start, stop, days))
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                onKeyword = { keyword -> viewModel.scheduler.addKeyword(ch, keyword) },
                onDismiss = {
                    manualRecordingFor = null
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                }
            )
        }
        menuTarget?.let { target ->
            ChannelContextMenu(
                target = target,
                channelName = guideChannelName(target.channel),
                englishEvent = target.channel.key in presentation.eventLabels ||
                    com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(target.channel.key) in presentation.eventLabels,
                reminderSet = target.block?.program?.let { p -> user.reminders.any { it.channelKey == com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(target.channel.key) && it.startMs == p.startMs } } == true,
                onRemind = { p -> viewModel.toggleReminder(target.channel, p); menuTarget = null },
                recordLabel = recordLabel(target.channel, target.block?.program),
                onRecord = { p -> menuTarget = null; doRecord(target.channel, p) },
                seriesLabel = seriesLabel(target.channel, target.block?.program),
                onSeries = { p -> menuTarget = null; doSeries(target.channel, p) },
                onSeriesNew = { p -> menuTarget = null; doSeries(target.channel, p, newOnly = true) },
                onScheduleRecording = { menuTarget = null; manualRecordingFor = target.channel },
                canRestart = viewModel.canWatchFromStart(target.channel),
                restartLabel = viewModel.restartLabel(target.channel),
                onRestart = {
                    menuTarget = null
                    if (viewModel.watchFromStart(target.channel)) goFullscreen()
                },
                isFavorite = target.channel.key in user.favorites,
                inFavoritesGroup = ui.selectedGroupId == ChannelGroup.FAVORITES,
                inRecentGroup = ui.selectedGroupId == ChannelGroup.RECENT,
                onRemoveRecent = {
                    viewModel.removeFromRecent(target.channel.key)
                    menuTarget = null
                    com.nuvio.tv.livetv.record.LiveTvNotice.show("Removed from recently watched")
                },
                now = now,
                onDismiss = { menuTarget = null },
                onWatch = { menuTarget = null; viewModel.preview(target.channel); goFullscreen() },
                onCatchup = { program ->
                    menuTarget = null
                    if (viewModel.playCatchup(target.channel, program)) goFullscreen()
                },
                onToggleFavorite = { viewModel.toggleFavorite(target.channel); menuTarget = null },
                onMoveFavorite = { d ->
                    viewModel.moveFavorite(target.channel, d)
                    row = (row + d).coerceIn(0, (channels.size - 1).coerceAtLeast(0))
                },
                customGroupId = ui.selectedGroupId.takeIf { it.startsWith(ChannelGroup.CUSTOM_PREFIX) },
                onMoveInGroup = { gid, d ->
                    viewModel.moveInGroup(gid, target.channel, d)
                    row = (row + d).coerceIn(0, (channels.size - 1).coerceAtLeast(0))
                },
                onRemoveFromGroup = { gid -> viewModel.removeFromGroup(gid, target.channel); menuTarget = null },
                onRename = {
                    menuTarget = null
                    textPrompt = TextPrompt(
                        title = "Rename channel",
                        initial = target.channel.name,
                        hint = "Leave empty to use the playlist name",
                        onConfirm = { viewModel.renameChannel(target.channel, it) }
                    )
                },
                onChangeEpg = { menuTarget = null; epgPickerFor = target.channel },
                onChangeLogo = { menuTarget = null; logoPickerFor = target.channel },
                onRenumber = {
                    menuTarget = null
                    textPrompt = TextPrompt(
                        title = "Channel number",
                        initial = target.channel.number.toString(),
                        hint = "Leave empty to use the playlist number",
                        numeric = true,
                        onConfirm = { viewModel.setChannelNumber(target.channel, it.trim().toIntOrNull()) }
                    )
                },
                onHide = {
                    viewModel.hideChannel(target.channel)
                    menuTarget = null
                },
                canReorder = viewModel.canReorder(ui.selectedGroupId),
                onReorder = {
                    menuTarget = null
                    reorderGroupId = ui.selectedGroupId
                    reorderList = if (ui.stations == null) channels else ui.ungroupedChannels
                    reorderActive = true
                    reorderKey = target.channel.key
                    row = reorderList.indexOfFirst { it.key == target.channel.key }.coerceAtLeast(0)
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                onCopy = { menuTarget = null; copyPickerFor = target.channel },
                onCopyMany = {
                    menuTarget = null
                    copyPickChannels = if (ui.stations == null) channels else ui.ungroupedChannels
                    copyPicked = setOf(target.channel.key)
                    copyPickMode = true
                    row = copyPickChannels.indexOfFirst { it.key == target.channel.key }.coerceAtLeast(0)
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                isCopyHere = viewModel.isCopyIn(ui.selectedGroupId, target.channel),
                onRemoveCopy = { viewModel.removeCopy(ui.selectedGroupId, target.channel); menuTarget = null },
                onPickFavorites = {
                    menuTarget = null
                    favoritesChannels = if (ui.stations == null) channels else ui.ungroupedChannels
                    pendingFavorites = user.favorites.toSet() intersect channels.map { it.key }.toSet()
                    favoritesMode = true
                    row = favoritesChannels.indexOfFirst { it.key == target.channel.key }.coerceAtLeast(0)
                    scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
                },
                onManageVisibility = {
                    menuTarget = null
                    val list = viewModel.channelsWithHidden()
                    // Where the channel sits on screen now, so it stays right there once the
                    // hidden channels are back in the list. (The list used to jump: hidden
                    // channels above it pushed everything down, off what you'd picked.)
                    val oldIdx = channels.indexOfFirst { it.key == target.channel.key }.takeIf { it >= 0 } ?: row
                    val slot = (oldIdx - listState.firstVisibleItemIndex).coerceAtLeast(0)
                    val slotOffset = listState.firstVisibleItemScrollOffset
                    visibilityChannels = list
                    pendingHidden = user.hiddenChannels intersect list.map { it.key }.toSet()
                    visibilityMode = true
                    row = list.indexOfFirst { it.key == target.channel.key }.coerceAtLeast(0)
                    scope.launch {
                        delay(40) // once the longer list is in place
                        listState.scrollToItem((row - slot).coerceAtLeast(0), if (row - slot >= 0) slotOffset else 0)
                        delay(20)
                        runCatching { gridFocus.requestFocus() }
                    }
                },
                onHideGroup = {
                    viewModel.hideGroup(target.channel.groupId)
                    menuTarget = null
                },
                onProgramInfo = { menuTarget = null; infoFromMenu = true; infoTarget = target },
                focusProgramInfo = menuOnInfo,
                streamProgram = if (target.block?.program?.channelNameSchedule != null) null
                    else target.block?.program ?: viewModel.currentProgram(target.channel.key),
                onFindInNuvio = { p -> menuTarget = null; findInNuvio(p, target.channel) },
                onSearch = { menuTarget = null; LiveTvSearchBridge.origin.value = LiveTvSearchBridge.GUIDE; onOpenNuvioSearch() },
                onRefresh = { menuTarget = null; viewModel.refresh() },
                onGuideDisplay = { menuTarget = null; guideGearOpen = true },
                onSettings = { menuTarget = null; onOpenSettings() }
            )
        }
        if (guideGearOpen && guideFiltersOpen) {
            GuideFiltersPanel(
                state = viewModel.guideFilterSession,
                onDismiss = { guideFiltersOpen = false }
            )
        } else if (guideGearOpen) {
            GuideGearPanel(
                settings = settings,
                onChange = { f -> viewModel.updateSettings(f) },
                filtersActive = channelFilters.active,
                onFilters = { guideFiltersOpen = true },
                onSettings = { guideGearOpen = false; onOpenSettings() },
                onDismiss = { guideGearOpen = false; scope.launch { delay(60); runCatching { gridFocus.requestFocus() } } }
            )
        }
        infoTarget?.let { target ->
            ProgramInfoDialog(
                target = target,
                channelName = guideChannelName(target.channel),
                englishEvent = target.channel.key in presentation.eventLabels ||
                    com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(target.channel.key) in presentation.eventLabels,
                now = now,
                use24h = settings.use24HourClock,
                showEpisode = settings.showEpisodeNumbers,
                onDismiss = {
                    infoTarget = null
                    if (infoFromMenu) { menuOnInfo = true; menuTarget = target }
                },
                onFind = { p -> infoTarget = null; findInNuvio(p, target.channel) },
                onWatch = { infoTarget = null; playChannel(target.channel) },
                onCatchup = { p ->
                    infoTarget = null
                    if (viewModel.playCatchup(target.channel, p)) goFullscreen()
                },
                reminderSet = target.block?.program?.let { p -> user.reminders.any { it.channelKey == com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(target.channel.key) && it.startMs == p.startMs } } == true,
                onRemind = { p -> viewModel.toggleReminder(target.channel, p); infoTarget = null },
                recordLabel = recordLabel(target.channel, target.block?.program),
                onRecord = { p -> infoTarget = null; doRecord(target.channel, p) },
                canRestart = viewModel.canWatchFromStart(target.channel),
                onRestart = {
                    infoTarget = null
                    if (viewModel.watchFromStart(target.channel)) goFullscreen()
                }
            )
        }
        }
        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        textPrompt?.let { prompt ->
            TextInputDialog(
                title = prompt.title,
                initial = prompt.initial,
                hint = prompt.hint,
                confirmLabel = "Save",
                numeric = prompt.numeric,
                onDismiss = { textPrompt = null },
                onConfirm = { value -> prompt.onConfirm(value); textPrompt = null }
            )
        }
        pinGroup?.let { g ->
            TextInputDialog(
                title = if (pinWrong) "Wrong PIN, try again" else if (pinRemovesLock) "Enter your PIN to remove the lock" else "\"${g.title}\" is locked. Enter your PIN",
                initial = "",
                hint = "PIN",
                confirmLabel = if (pinRemovesLock) "Remove lock" else "Unlock",
                numeric = true,
                onDismiss = { pinGroup = null; pinRemovesLock = false },
                onConfirm = { pin ->
                    if (pinRemovesLock) {
                        if (viewModel.checkPin(pin)) { viewModel.setGroupLocked(g.id, false); pinGroup = null; pinRemovesLock = false } else pinWrong = true
                    } else if (viewModel.unlockGroup(g, pin)) {
                        pinGroup = null
                        viewModel.selectGroup(g.id)
                        scope.launch { delay(80); runCatching { gridFocus.requestFocus() } }
                    } else pinWrong = true
                }
            )
        }
        copyPickerFor?.let { ch ->
            GroupPickerDialog(
                channel = ch,
                groups = viewModel.copyTargets(ch),
                title = "Copy \"${ch.name}\" to…",
                onDismiss = { copyPickerFor = null },
                onPick = { g -> viewModel.copyToGroup(g.id, ch); copyPickerFor = null },
                onNewGroup = {
                    copyPickerFor = null
                    textPrompt = TextPrompt(
                        title = "New group",
                        initial = "",
                        hint = "Group name",
                        onConfirm = { name -> viewModel.createGroupWith(name, ch) }
                    )
                }
            )
        }
        if (copyTargetPicker) {
            val picks = copyPickChannels.filter { it.key in copyPicked }
            GroupPickerDialog(
                channel = null,
                groups = viewModel.bulkCopyTargets(),
                title = "Copy ${picks.size} ${if (picks.size == 1) "channel" else "channels"} to…",
                onDismiss = { copyTargetPicker = false },
                onPick = { g ->
                    val added = viewModel.copyChannelsToGroup(g.id, picks)
                    copyTargetPicker = false
                    copyPickMode = false
                    com.nuvio.tv.livetv.record.LiveTvNotice.show(
                        if (added == 0) "Already in ${g.title}" else "Copied $added ${if (added == 1) "channel" else "channels"} to ${g.title}"
                    )
                },
                onNewGroup = {
                    copyTargetPicker = false
                    textPrompt = TextPrompt(
                        title = "New group",
                        initial = "",
                        hint = "Group name",
                        onConfirm = { name ->
                            viewModel.createGroupWithChannels(name, picks)
                            copyPickMode = false
                            com.nuvio.tv.livetv.record.LiveTvNotice.show(
                                "Copied ${picks.size} ${if (picks.size == 1) "channel" else "channels"} to ${name.trim().ifBlank { "My group" }}"
                            )
                        }
                    )
                }
            )
        }
        bulkVisibility?.let { bulk ->
            val forGroups = bulk == BulkVisibility.HIDE_GROUPS || bulk == BulkVisibility.SHOW_GROUPS
            val hide = bulk == BulkVisibility.HIDE_GROUPS || bulk == BulkVisibility.HIDE_CHANNELS
            fun close() {
                bulkVisibility = null
                // Back where you were in the list.
                if (forGroups) jumpToGroup(groupVisibilityFocus)
                else scope.launch { delay(60); runCatching { gridFocus.requestFocus() } }
            }
            ActionMenuDialog(
                title = when (bulk) {
                    BulkVisibility.HIDE_GROUPS -> "Hide all groups?"
                    BulkVisibility.SHOW_GROUPS -> "Show all groups?"
                    BulkVisibility.HIDE_CHANNELS -> "Hide all channels?"
                    BulkVisibility.SHOW_CHANNELS -> "Show all channels?"
                },
                // Cancel first, so a stray OK changes nothing.
                actions = listOf(
                    "Cancel" to { close() },
                    (if (hide) "Hide all" else "Show all") to {
                        when (bulk) {
                            BulkVisibility.HIDE_GROUPS -> groupHiddenPending = groupVisibilityList.orEmpty().map { it.id }.toSet()
                            BulkVisibility.SHOW_GROUPS -> groupHiddenPending = emptySet()
                            BulkVisibility.HIDE_CHANNELS -> pendingHidden = visibilityChannels.map { it.key }.toSet()
                            BulkVisibility.SHOW_CHANNELS -> pendingHidden = emptySet()
                        }
                        close()
                    }
                ),
                onDismiss = { close() }
            )
        }
        groupMenu?.let { g ->
            val isCustom = g.id.startsWith(ChannelGroup.CUSTOM_PREFIX)
            val favAddText = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_guide_add_favorite_group)
            val favRemoveText = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_guide_remove_favorite_group)
            ActionMenuDialog(
                title = g.title,
                actions = buildList {
                    if (g.id == ChannelGroup.RECENT) {
                        add("Clear recently watched" to {
                            groupMenu = null
                            viewModel.clearRecent()
                            com.nuvio.tv.livetv.record.LiveTvNotice.show("Recently watched cleared")
                        })
                        return@buildList
                    }
                    add("Rename group…" to {
                        groupMenu = null
                        textPrompt = TextPrompt(
                            title = "Rename group",
                            initial = g.title,
                            hint = if (isCustom) "Group name" else "Leave empty to use the playlist name",
                            onConfirm = { viewModel.renameGroup(g.id, it) }
                        )
                    })
                    if (viewModel.isGroupFavorite(g.id)) add(favRemoveText to {
                        viewModel.setGroupFavorite(g.id, false); groupMenu = null
                    }) else add(favAddText to {
                        viewModel.setGroupFavorite(g.id, true); groupMenu = null
                    })
                    if (viewModel.parentalEnabled()) {
                        if (viewModel.isGroupLockSet(g.id)) add("Remove parental lock…" to {
                            groupMenu = null
                            pinRemovesLock = true
                            pinWrong = false
                            pinGroup = g
                        }) else add("Lock with PIN" to {
                            groupMenu = null
                            viewModel.setGroupLocked(g.id, true)
                            if (ui.selectedGroupId == g.id) viewModel.selectGroup(ui.defaultGroupId)
                        })
                    }
                    if (g.id != ChannelGroup.FAVORITES && g.id != ChannelGroup.RECENT) add("Pick favorites…" to {
                        groupMenu = null
                        val list = viewModel.channelsInGroup(g.id)
                        if (list.isEmpty()) {
                            com.nuvio.tv.livetv.record.LiveTvNotice.show("No channels in ${g.title}")
                        } else {
                            if (ui.selectedGroupId != g.id) viewModel.selectGroup(g.id)
                            favoritesChannels = list
                            pendingFavorites = user.favorites.toSet() intersect list.map { it.key }.toSet()
                            favoritesMode = true
                            row = 0
                            nameFocus = settings.browseByChannelName
                            scope.launch { delay(80); listState.scrollToItem(0); runCatching { gridFocus.requestFocus() } }
                        }
                    })
                    if (g.id != ChannelGroup.RECENT) add("Copy channels to group…" to {
                        groupMenu = null
                        val list = viewModel.channelsInGroup(g.id)
                        if (list.isEmpty()) {
                            com.nuvio.tv.livetv.record.LiveTvNotice.show("No channels in ${g.title}")
                        } else {
                            if (ui.selectedGroupId != g.id) viewModel.selectGroup(g.id)
                            copyPickChannels = list
                            copyPicked = emptySet()
                            copyPickMode = true
                            row = 0
                            nameFocus = settings.browseByChannelName
                            scope.launch { delay(80); listState.scrollToItem(0); runCatching { gridFocus.requestFocus() } }
                        }
                    })
                    add("Manage visibility…" to {
                        groupMenu = null
                        val all = viewModel.groupsWithHidden()
                        groupVisibilityList = all
                        groupHiddenPending = user.hiddenGroups intersect all.map { it.id }.toSet()
                        // Starts on the group you opened it from, not back at the top.
                        if (all.any { it.id == g.id }) { groupVisibilityFocus = g.id; jumpToGroup(g.id) }
                        else scope.launch { delay(80); runCatching { groupsFocus.requestFocus() } }
                    })
                    add("Reorder groups…" to {
                        groupMenu = null
                        groupWorking = ui.groups.filter { !it.special }
                        groupReorderId = g.id
                        groupReorderMode = true
                        groupTicked = emptySet()
                        groupReorderFocus = g.id
                        scope.launch { delay(80); runCatching { groupsFocus.requestFocus() } }
                    })
                    add("Move up" to { viewModel.moveGroup(g.id, -1) })
                    add("Move down" to { viewModel.moveGroup(g.id, 1) })
                    add("New group…" to {
                        groupMenu = null
                        textPrompt = TextPrompt(
                            title = "New group", initial = "", hint = "Group name",
                            onConfirm = { name -> viewModel.createGroupWith(name, null) }
                        )
                    })
                    add("Hide group" to { viewModel.hideGroup(g.id); groupMenu = null })
                    if (isCustom) add("Delete group" to { viewModel.deleteGroup(g.id); groupMenu = null })
                },
                onDismiss = { groupMenu = null }
            )
        }
        audioOptions?.let { tracks ->
            ActionMenuDialog(
                title = "Audio",
                actions = tracks.map { option ->
                    (option.label + if (option.selected) "  ·  Selected" else "") to {
                        viewModel.playback.pickAudio(option)
                        audioOptions = null
                    }
                }.ifEmpty {
                    listOf("No audio tracks available" to { audioOptions = null })
                },
                onDismiss = { audioOptions = null }
            )
        }

        if (numberBuffer.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp, end = 32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NuvioTheme.colors.BackgroundElevated)
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                LiveText(numberBuffer, size = 34.sp, weight = FontWeight.Bold)
            }
        }
        }
    
        BoxPart { // Its own part of the guide screen (see [BoxPart]).
        // ---------------------------------------------------------------- full screen
        if (fullscreen) {
            // Back, or Stop (a remote button): Stop leaves the same way but nothing keeps playing.
            fun leaveFullscreen(stop: Boolean) {
                fullscreenComing = false
                val recordingReturn = com.nuvio.tv.livetv.record.RecordingLaunch.takeReturn()
                if (recordingReturn != null || viewModel.catchup.value?.recordingId != null) {
                    // A recording from Recordings / the Calendar: its spot is kept, and Back goes back there.
                    viewModel.stopRecordingPlayback()
                    fullscreenShown = false
                    if (recordingReturn != null) onReturnTo(recordingReturn) else exitFullscreenTick++
                } else if (com.nuvio.tv.livetv.sports.SportsLaunch.takeReturnToSports()) {
                    if (stop) stopPlaying()
                    // Keep the picture full screen throughout the transition back to Sports.
                    onReturnToSports()
                } else {
                    if (stop) stopPlaying() else stopIfNoPreview()
                    fullscreenShown = false; exitFullscreenTick++
                }
            }
            LiveTvPlayerScreen(
                onBack = { leaveFullscreen(stop = false) },
                onStop = { leaveFullscreen(stop = true) },
                onFindInNuvio = { com.nuvio.tv.livetv.record.RecordingLaunch.clearReturn(); com.nuvio.tv.livetv.sports.SportsLaunch.clearReturn(); fullscreenComing = false; fullscreenShown = false; exitFullscreenTick++; onFindInNuvio() },
                onOpenNuvioTitle = { t -> com.nuvio.tv.livetv.record.RecordingLaunch.clearReturn(); com.nuvio.tv.livetv.sports.SportsLaunch.clearReturn(); fullscreenComing = false; fullscreenShown = false; exitFullscreenTick++; onOpenNuvioTitle(t) },
                onOpenGuide = {
                    // The TV Guide tile: the guide itself, never back to Sports or Recordings.
                    com.nuvio.tv.livetv.record.RecordingLaunch.clearReturn()
                    com.nuvio.tv.livetv.sports.SportsLaunch.clearReturn()
                    fullscreenComing = false
                    if (viewModel.catchup.value?.recordingId != null) viewModel.stopRecordingPlayback()
                    else stopIfNoPreview()
                    fullscreenShown = false; exitFullscreenTick++
                },
                onBackToGroups = { com.nuvio.tv.livetv.record.RecordingLaunch.clearReturn(); com.nuvio.tv.livetv.sports.SportsLaunch.clearReturn(); fullscreenComing = false; stopIfNoPreview(); fullscreenShown = false; savedSpot = null; pickerOnReturn = true; exitFullscreenTick++ },
                embedded = true,
                onOpenSettings = onOpenSettings,
                onOpenSportsMultiview = { panes -> onOpenSportsMultiview(panes, playback.channelKey) },
                onOpenMultiview = onOpenMultiview,
                onOpenSportsGame = { id ->
                    // Leaving full screen for the Sports page: Back there comes back to full screen.
                    com.nuvio.tv.livetv.record.RecordingLaunch.clearReturn()
                    com.nuvio.tv.livetv.sports.SportsLaunch.clearReturn()
                    fullscreenComing = false
                    onOpenSportsGame(id)
                },
                viewModel = viewModel
            )
        }
        }
    }
    }
    }
}

private fun channelColumnWidth(s: LiveTvSettings): Dp {
    // Wider with a bigger Guide Size, so longer names still fit at the bigger text.
    // Paper "Live TV v3 · Guide": the cell's 12dp padding each side, then a number just wide
    // enough for 4 digits, the logo and the name (badges share the name's space), each 8dp apart.
    val k = guideScale(s).coerceAtLeast(1f)
    var w = 24.dp
    if (s.showChannelNumbers) w += 36.dp * k
    if (s.showChannelLogos) w += 56.dp * k
    if (s.showChannelNames) w += 150.dp * k
    return w.coerceAtLeast(80.dp)
}

// ==================================================================== header

@Composable
private fun channelNameScheduleLabel(schedule: ChannelNameSchedule): String =
    androidx.compose.ui.res.stringResource(
        if (schedule == ChannelNameSchedule.ESTIMATED_END) com.nuvio.tv.R.string.livetv_guide_channel_name_estimated
        else com.nuvio.tv.R.string.livetv_guide_channel_name_schedule,
    )

@Composable
private fun GuideHeader(
    /** On Watch Live: where Down from the launcher's top bar lands. */
    watchLiveModifier: Modifier = Modifier,
    channel: LiveChannel?,
    channelName: String,
    englishEvent: Boolean,
    block: GuideBlock?,
    /** The channel's group, for the line shown when nothing is listed. */
    groupName: String? = null,
    /** Picture quality badge ("4K", "FHD"…), when the playlist, add-on or last playback says. */
    quality: String? = null,
    /** Language codes the playlist or add-on gives for the channel (badge). */
    languages: List<String> = emptyList(),
    /** Which playlist the channel comes from (setting "Show playlist in info panel"). */
    playlistName: String?,
    settings: LiveTvSettings,
    now: Long,
    showPreview: Boolean,
    status: String?,
    isFavorite: Boolean = false,
    onWatchLive: () -> Unit = {},
    onAudio: () -> Unit = {},
    onFavorite: () -> Unit = {},
    /** Where the preview window is on screen (null when it isn't shown). */
    onPreviewBounds: (androidx.compose.ui.geometry.Rect?) -> Unit = {}
) {
    if (!settings.showProgramDetails && !showPreview) {
        // Info panel and preview both off: only the import status, if any. The launcher's top
        // bar already shows the page and the clock; the guide actions sit beside the chips.
        status?.let {
            LiveText(
                it,
                color = NuvioTheme.colors.TextSecondary,
                size = 13.sp,
                modifier = Modifier.padding(horizontal = FranklinLayout.ScreenMarginHorizontal, vertical = 4.dp)
            )
        }
        return
    }
    // Standard or small ("Small info & preview"): the small one leaves room for more channels.
    val small = settings.smallHeader
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Paper Live TV "Live Hero Section": 146dp, details left, preview right, 24dp apart,
            // straight on the page (no panel) and on the launcher's 32dp margins.
            .height(if (small) 116.dp else 146.dp)
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
        horizontalArrangement = Arrangement.spacedBy(if (small) 16.dp else 24.dp)
    ) {
        // Paper "Live TV v3 · Guide (with EPG / no EPG)": the details start on the launcher's
        // content edge, like the top bar and the chips below (no poster or logo box in front of
        // them); text in the launcher's type tokens. No listings: the channel's name, its group
        // and "No programme info" (no made-up times), never a blank or squeezed line.
        val hid = remember(settings.guideInfoHidden) { BarPart.parse(settings.guideInfoHidden) }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.Center
        ) {
            if (settings.showProgramDetails && channel != null) {
                // Paper "Live TV v3 · Guide (with EPG / no EPG)": one meta line (Live, number and
                // name, group, times, quality and language badges), the title, what it's about,
                // then the buttons. No listings: the channel's name is the title and the line
                // under it says so; no made-up times. Time left and progress are in the preview.
                val schedule = block?.program?.channelNameSchedule
                val p = if (schedule == null) rememberShowDetails(channel.key, block?.program) else block?.program
                val listed = block?.program != null
                val onNow = block != null && now in block.startMs until block.stopMs
                val dayLabels = rememberGuideDayLabels()
                val body = FranklinTheme.typography.body
                if (!small && (GuideInfoPart.CHANNEL !in hid || GuideInfoPart.TAGS !in hid)) {
                    Row(modifier = Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (GuideInfoPart.TAGS !in hid && schedule == null && (onNow || !listed)) {
                            GuideLivePill()
                            Spacer(Modifier.width(NuvioTheme.spacing.sm))
                        }
                        val label = buildList {
                            if (GuideInfoPart.CHANNEL !in hid) {
                                // The title is the channel's name when nothing is listed: not twice.
                                val numberName = listOfNotNull(
                                    channel.number.toString().takeIf { settings.showChannelNumbers },
                                    channelName.takeIf { listed }
                                ).joinToString("  ")
                                if (numberName.isNotBlank()) add(numberName)
                                groupName?.takeIf { it.isNotBlank() }?.let { add(it) }
                                playlistName?.let { add(it) }
                            }
                            if (listed && block != null && GuideInfoPart.TIME !in hid) {
                                add(dayLabels.dayClock(block.startMs, now, settings.use24HourClock) + " – " + formatClock(block.stopMs, settings.use24HourClock))
                            }
                            schedule?.let { add(channelNameScheduleLabel(it)) }
                        }.joinToString("  ·  ")
                        if (label.isNotBlank()) GuideText(label, body, NuvioTheme.colors.TextSecondary, Modifier.weight(1f, fill = false))
                        quality?.let {
                            Spacer(Modifier.width(NuvioTheme.spacing.sm))
                            GuideBadge(it)
                        }
                        if (languages.isNotEmpty()) {
                            Spacer(Modifier.width(NuvioTheme.spacing.xs))
                            GuideBadge(languages.take(2).joinToString(" ") { it.substringBefore('-').uppercase() } +
                                (if (languages.size > 2) " +${languages.size - 2}" else ""), muted = true)
                        }
                        if (GuideInfoPart.TAGS !in hid && channel.catchup != null && schedule == null) {
                            Spacer(Modifier.width(NuvioTheme.spacing.xs))
                            GuideBadge("Catch-up", muted = true)
                        }
                    }
                    Spacer(Modifier.height(NuvioTheme.spacing.sm))
                }
                if (GuideInfoPart.TITLE !in hid) {
                    GuideText(
                        text = p?.infoTitleForGuide(englishEvent) ?: channelName,
                        style = if (small) FranklinTheme.typography.headline else GuideHeaderTitle,
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.fillMaxWidth(),
                        marquee = true
                    )
                }
                // What the show is about, in as many lines as fit above the buttons (none at all
                // rather than one squeezed under them). Nothing listed: what the channel plays
                // (24/7 channels, from your add-ons) or plainly that there's no programme info.
                val description = if (listed) p?.descriptionText?.takeIf { it.isNotBlank() && GuideInfoPart.DESCRIPTION !in hid }
                    else null
                val aboutText = if (!listed && schedule == null) rememberChannelAbout(channel, p)?.let { aboutLine(it) }?.takeIf { it.isNotBlank() } else null
                when {
                    description != null -> BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                        val lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { body.lineHeight.toDp() }
                        val lines = ((maxHeight - NuvioTheme.spacing.xs) / lineHeight).toInt().coerceAtMost(2)
                        if (lines >= 1) Column {
                            Spacer(Modifier.height(NuvioTheme.spacing.xs))
                            GuideText(description, body, NuvioTheme.colors.TextSecondary, Modifier.widthIn(max = 600.dp), maxLines = lines)
                        }
                    }
                    !listed -> {
                        Spacer(Modifier.height(NuvioTheme.spacing.xs))
                        GuideText(aboutText ?: "No programme info for this channel.", body,
                            if (aboutText != null) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextTertiary)
                    }
                }
                Spacer(Modifier.height(if (small) NuvioTheme.spacing.sm else NuvioTheme.spacing.md))
                // Paper "Hero Connected CTAs": the same connected group as the Home hero.
                FranklinButtonGroup {
                    FranklinConnectedButton(
                        text = "Watch Live",
                        leadingIcon = FranklinHugeIcons.Play,
                        position = FranklinShapes.GroupPosition.First,
                        emphasis = FranklinButtonEmphasis.High,
                        size = FranklinButtonSize.Compact,
                        onClick = onWatchLive,
                        modifier = watchLiveModifier
                    )
                    FranklinConnectedButton(
                        text = "Audio",
                        leadingIcon = FranklinIcons.Speaker,
                        position = FranklinShapes.GroupPosition.Middle,
                        emphasis = FranklinButtonEmphasis.High,
                        size = FranklinButtonSize.Compact,
                        onClick = onAudio
                    )
                    FranklinConnectedButton(
                        text = if (isFavorite) "Favorited" else "Favorite",
                        leadingIcon = if (isFavorite) androidx.compose.material.icons.Icons.Default.Star
                            else androidx.compose.material.icons.Icons.Default.StarBorder,
                        position = FranklinShapes.GroupPosition.Last,
                        emphasis = FranklinButtonEmphasis.High,
                        size = FranklinButtonSize.Compact,
                        onClick = onFavorite
                    )
                }
            } else if (status != null) {
                LiveText(status, color = NuvioTheme.colors.TextSecondary)
            }
        }
        // The preview window's place (Paper "Live PiP Preview", 16:9 at the right). The video and
        // its labels are drawn by the guide over this spot (one view for the preview and full
        // screen); this only reports where it is.
        if (showPreview) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f)
                    .onGloballyPositioned { onPreviewBounds(it.boundsInRoot()) }
            )
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onPreviewBounds(null) } }
        }
    }
}

/** The guide's text sizes: the header title (Paper --text-lg 22 / --leading-lg 28) and the rows'
 *  channel names and shows, a step below the launcher's row title so more fits per row. */
private val GuideHeaderTitle = com.jio.franklin.ui.theme.DefaultFranklinTypography.screenTitle.copy(fontSize = 22.sp, lineHeight = 28.sp)
private val GuideRowText = com.jio.franklin.ui.theme.DefaultFranklinTypography.rowTitle.copy(fontSize = 13.sp, lineHeight = 18.sp)
private val GuideRowTextFocused = com.jio.franklin.ui.theme.DefaultFranklinTypography.rowTitleFocused.copy(fontSize = 13.sp, lineHeight = 18.sp)

/** The preview window's corner (Paper "Live PiP Preview": 16dp). One value for the clip, the edge
 *  and the corners painted over the video surface, so they meet exactly. */
private val PreviewCorner = 16.dp

/** Paper "Live PiP Preview" labels, over the video: CH number and LIVE at the top; "Live Preview",
 *  the time left and the show's progress at the bottom (the bottom only when the guide lists it). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.PreviewLabels(
    channel: LiveChannel,
    show: EpgProgram?,
    now: Long,
    showNumber: Boolean
) {
    val surface = FranklinTheme.colors.surface
    Box(
        Modifier.matchParentSize().background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to surface.copy(alpha = 0.38f), 0.4f to Color.Transparent, 1f to surface.copy(alpha = 0.9f)
            )
        )
    )
    Column(
        Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showNumber) androidx.tv.material3.Text(
                "CH ${channel.number}",
                style = FranklinTheme.typography.monoTag,
                color = FranklinTheme.colors.onSurface,
                modifier = Modifier.background(surface.copy(alpha = 0.82f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.background(surface.copy(alpha = 0.82f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(5.dp).background(LIVE_RED, RoundedCornerShape(50)))
                Spacer(Modifier.width(4.dp))
                androidx.tv.material3.Text("LIVE", style = FranklinTheme.typography.monoTag, color = FranklinTheme.colors.onSurface)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                androidx.tv.material3.Text("Live Preview", style = FranklinTheme.typography.caption, color = FranklinTheme.colors.onSurface)
                Spacer(Modifier.weight(1f))
                if (show != null) androidx.tv.material3.Text(
                    minutesLeftLabel(show.stopMs, now),
                    style = FranklinTheme.typography.monoTag,
                    color = FranklinTheme.colors.onSurfaceVariant
                )
            }
            if (show != null) ProgressBar(
                fraction = ((now - show.startMs).toFloat() / (show.stopMs - show.startMs).coerceAtLeast(1)).coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth(),
                color = FranklinTheme.colors.primary,
                trackColor = Color.White.copy(alpha = 0.24f)
            )
        }
    }
}

@Composable
internal fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    /** Overrides for when the bar sits on a solid highlight (otherwise it'd vanish into it). */
    color: Color? = null,
    trackColor: Color? = null
) {
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(trackColor ?: NuvioTheme.colors.Border)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(color ?: NuvioTheme.colors.Secondary)
        )
    }
}

// ==================================================================== rows

@Composable
private fun GuideRow(
    channel: LiveChannel,
    channelName: String,
    englishEvent: Boolean,
    programs: List<EpgProgram>,
    settings: LiveTvSettings,
    rowHeight: Dp,
    channelColWidth: Dp,
    /** Digits in the longest channel number in this list: the number column is just that wide. */
    numberDigits: Int = 4,
    windowStart: Long,
    now: Long,
    isFavorite: Boolean,
    isPlaying: Boolean,
    focusColumn: GuideColumn?,
    focusedBlock: GuideBlock?,
    /** In Manage visibility: true = shown, false = hidden. Null otherwise. */
    visible: Boolean? = null,
    /** In Copy channels to a group: true = picked, false = not. Null otherwise. */
    picked: Boolean? = null,
    onToggleVisibility: (() -> Unit)? = null,
    /** Picked up to be moved with "Reorder channels". */
    moving: Boolean = false,
    /** "Reorder channels" is on: every channel shows the move marker. */
    reorderMode: Boolean = false,
    /** "Browse by channel name": this row's channel name has the highlight. */
    nameFocused: Boolean = false,
    /** Picture quality seen when this channel last played ("4K", "FHD", "HD", "SD"). */
    quality: String? = null,
    /** Start times of this channel's shows you've set a reminder for. */
    reminderStarts: Set<Long> = emptySet(),
    /** Being recorded: from when to when (shows in this span get a red REC dot). */
    recordingSpan: Pair<Long, Long>? = null,
    /** Start times of shows set to record (a red dot too). */
    scheduledStarts: Set<Long> = emptySet(),
    /** Width of the shows part of the row, measured once for the whole guide (null: measure here). */
    programAreaWidth: Dp? = null
) {
    val windowEnd = windowStart + guideWindowMs(settings)
    val cellShape = RoundedCornerShape(liveCorner())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .padding(vertical = 2.dp)
            .graphicsLayer { alpha = if (visible == false) 0.45f else 1f }
            .then(if (onToggleVisibility != null) Modifier.clickable(onClick = onToggleVisibility) else Modifier)
    ) {
        // Channel cell
        // The channel cell is never highlighted; the program under the cursor is.
        // …except while it's being moved with Reorder channels.
        val channelFocused = moving || nameFocused
        val playingMark = isPlaying && settings.markPlayingChannel && !reorderMode && !moving
        // The channel picked up to move: its own color (gold), apart from the highlight.
        // The channel that's playing (Paper "Live TV v3 · Guide", first row): a raised cell with a
        // light edge, so it stands apart without a ring or a dot.
        val cell = when {
            moving -> LiveCellColors(NuvioTheme.colors.Rating, NuvioTheme.colors.Rating, Color.Black)
            playingMark && !nameFocused -> LiveCellColors(
                FranklinTheme.colors.surfaceContainerHigh, Color.White.copy(alpha = 0.14f), NuvioTheme.colors.TextPrimary
            )
            else -> liveCellColors(focused = nameFocused, idle = guideSurface())
        }
        Row(
            modifier = Modifier
                .width(channelColWidth)
                .fillMaxHeight()
                .padding(end = 6.dp)
                .glassTile(
                    cell.background,
                    if (cell.border == Color.Transparent) GuideGlassEdge else cell.border,
                    cellShape,
                    // Same thin edge as the group tiles (the gold "being moved" edge is thicker).
                    edgeWidth = if (moving) 2.dp else 1.dp
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Paper "Live TV v3 · Guide": the logo, then the name with the number and the
            // quality and language badges under it, all from the cell's left edge (no number
            // column in front of the logo). Short rows or two-line names: the number goes in
            // front of the name instead.
            val showBadges = !reorderMode && !moving && visible == null
            val metaLine = !settings.twoLineChannelNames && rowHeight >= 44.dp
            val languages = remember(channel.key, channel.guideLanguage) { guideChannelLanguages(channel) }
            val secondary = if (channelFocused) cell.text.copy(alpha = 0.72f) else NuvioTheme.colors.TextTertiary
            if (settings.showChannelLogos) {
                ChannelLogo(channel.logo, backup = channel.logoBackup, size = (rowHeight - 16.dp).coerceIn(18.dp, 32.dp))
                Spacer(Modifier.width(NuvioTheme.spacing.sm))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (settings.showChannelNames) {
                    val twoLines = settings.twoLineChannelNames
                    val name = if (settings.showChannelNumbers && !metaLine) "${channel.number}  $channelName" else channelName
                    GuideText(
                        name,
                        gstyle(if (isPlaying || channelFocused) GuideRowTextFocused else GuideRowText),
                        cell.text,
                        Modifier.fillMaxWidth(),
                        // "Two-line channel names": a long name wraps onto a second line instead of
                        // being cut off. Otherwise the row you're on scrolls a long name.
                        maxLines = if (twoLines) 2 else 1,
                        marquee = !twoLines && (focusColumn != null || nameFocused || moving)
                    )
                }
                if (metaLine && (settings.showChannelNumbers || (showBadges && (quality != null || languages.isNotEmpty())))) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (settings.showChannelNumbers) GuideText(channel.number.toString(), gstyle(FranklinTheme.typography.monoTag), secondary)
                        if (showBadges) {
                            quality?.let { GuideCellBadge(it, secondary) }
                            if (languages.isNotEmpty()) GuideCellBadge(languages.take(2).joinToString(" ") { it.substringBefore('-').uppercase() }, secondary)
                        }
                    }
                }
            }
            // Catch-up available on this channel (not while managing visibility, like quality).
            if (channel.catchup != null && !reorderMode && !moving && visible == null) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = "Catch-up",
                    tint = if (channelFocused) cell.text else NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(gdp(14f))
                )
                Spacer(Modifier.width(3.dp))
            }
            if (isFavorite && !reorderMode && !moving) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = NuvioTheme.colors.Rating,
                    modifier = Modifier.size(gdp(14f))
                )
            }
            // Reordering: every channel shows the up/down marker; the one picked up in its color.
            if (reorderMode || moving) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = if (moving) "Moving" else "Can be moved",
                    tint = if (moving || nameFocused) cell.text else NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.size(gdp(18f))
                )
            }
            // Copy channels to a group: a tick on the channels picked.
            if (picked == true) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Picked",
                    tint = if (channelFocused || nameFocused) cell.text else NuvioTheme.colors.Secondary,
                    modifier = Modifier.size(gdp(16f))
                )
            }
            // Manage visibility: an eye for shown channels, a crossed-out eye for hidden ones.
            if (visible != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = if (visible) "Shown" else "Hidden",
                    // On the highlight, the highlight's text color (the accent color vanished on it).
                    tint = when {
                        channelFocused || nameFocused -> cell.text.copy(alpha = if (visible) 1f else 0.6f)
                        visible -> NuvioTheme.colors.Secondary
                        else -> NuvioTheme.colors.TextTertiary
                    },
                    modifier = Modifier.size(gdp(18f))
                )
            }
        }

        // Program blocks
        ProgramArea(programAreaWidth, Modifier.weight(1f).fillMaxHeight()) { totalW ->
            fun xOf(t: Long): Dp = totalW * ((t.coerceIn(windowStart, windowEnd) - windowStart) / guideWindowMs(settings).toFloat())

            // Worked out once per change of shows or time window, not on every redraw.
            val laid = remember(programs, windowStart, windowEnd) { layOutRow(programs, windowStart, windowEnd) }
            val visible = laid.visible
            // Highlighted in the program column: the whole empty row lights up, keeping its text
            // (in bold), instead of a small half-hour "No information" block.
            // (Also while the highlight is on the channel itself: a show lights up then too, and
            // the empty row showed a half-hour "No information" block instead.)
            val emptyRowFocused = visible.isEmpty() && focusColumn != null
            if (visible.isEmpty()) {
                val emptyColors = liveCellColors(
                    focused = emptyRowFocused,
                    idle = guideSurface().copy(alpha = 0.55f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 3.dp)
                        .clip(cellShape)
                        .background(emptyColors.background)
                        .border(1.dp, if (emptyColors.border == Color.Transparent) Color.White.copy(alpha = 0.09f) else emptyColors.border, cellShape)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // Paper "Live TV v3 · Guide (no EPG)": one cell across the row saying so.
                    GuideText(
                        "No programme info",
                        gstyle(if (emptyRowFocused) GuideRowTextFocused else GuideRowText),
                        if (emptyRowFocused) emptyColors.text else NuvioTheme.colors.TextTertiary
                    )
                }
            }
            // Every show (and gap) but the highlighted one is painted in one go (see GuideRowStrip);
            // the highlighted show stays a full block, so its title can scroll.
            val gapFill = guideSurface().copy(alpha = 0.55f)
            val idleFill = guideSurface()
            val strip = ArrayList<StripItem>()
            if (visible.isNotEmpty()) {
                // Gaps in a channel's listings (nothing listed for a while, then shows again).
                laid.gaps.forEach { (from, to) ->
                    val gx = xOf(from)
                    val gw = xOf(to) - gx
                    if (gw > 4.dp) strip += StripItem(
                        x = gx, width = gw,
                        // Something is on; the guide just doesn't say what.
                        title = if (gw > 90.dp) "No programme info" else "",
                        subtitle = null,
                        fill = gapFill, edge = Color.White.copy(alpha = 0.09f),
                        text = NuvioTheme.colors.TextTertiary, italic = true
                    )
                }
            }
            var focusedShow: (@Composable () -> Unit)? = null
            visible.forEach { p ->
                val x = xOf(p.startMs)
                val w = (xOf(p.stopMs) - x).coerceAtLeast(2.dp)
                val schedule = p.channelNameSchedule
                val live = schedule == null && now >= p.startMs && now < p.stopMs
                val past = p.stopMs <= now
                val isFocused = focusColumn != null && focusedBlock?.program == p
                val marks = titleMarks(p.titleForGuide(englishEvent))
                val subtitle = when {
                    schedule != null -> channelNameScheduleLabel(schedule)
                    settings.showProgramTimes && w > 64.dp -> formatRange(p.startMs, p.stopMs, settings.use24HourClock)
                    else -> null
                }
                val episode = p.episode?.takeIf { settings.showEpisodeNumbers && it.length <= 12 }
                val reminder = schedule == null && p.startMs in reminderStarts
                val recording = schedule == null && ((recordingSpan != null && p.stopMs > recordingSpan.first && p.startMs < recordingSpan.second) ||
                    p.startMs in scheduledStarts)
                val catchup = schedule == null && past && channel.catchup != null
                if (isFocused) {
                    val colors = liveCellColors(
                        focused = true,
                        idle = idleFill,
                        idleText = if (past) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
                    )
                    focusedShow = {
                        ProgramBlock(
                            title = marks.title,
                            // "Show times in the guide": start and end under the title.
                            subtitle = subtitle,
                            x = x, width = w,
                            colors = colors,
                            focused = true,
                            progress = if (live) p.progress(now) else null,
                            continuesLeft = p.startMs < windowStart,
                            liveTag = schedule == null && marks.live && !past,
                            newTag = schedule == null && marks.isNew,
                            episode = episode,
                            reminder = reminder,
                            recording = recording,
                            catchup = catchup
                        )
                    }
                } else {
                    strip += StripItem(
                        x = x, width = w,
                        title = (if (p.startMs < windowStart) "‹ " else "") + marks.title,
                        subtitle = subtitle,
                        // One color for every show (the progress bar already marks what's on now).
                        fill = idleFill, edge = GuideGlassEdge,
                        text = if (past) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary,
                        progress = if (live) p.progress(now) else null,
                        liveTag = schedule == null && marks.live && !past,
                        newTag = schedule == null && marks.isNew,
                        episode = episode,
                        reminder = reminder,
                        catchup = catchup,
                        recording = recording
                    )
                }
            }
            if (strip.isNotEmpty()) GuideRowStrip(strip, titleSize = gsp(13f), smallSize = gsp(11f), dotSize = gdp(9f), iconSize = gdp(13f))
            focusedShow?.invoke()
            // Highlight for an empty slot under the cursor.
            if (focusColumn != null && focusedBlock != null && focusedBlock.program == null && !emptyRowFocused) {
                val x = xOf(focusedBlock.startMs)
                val w = (xOf(focusedBlock.stopMs) - x).coerceAtLeast(2.dp)
                ProgramBlock(
                    title = "No programme info", subtitle = null, x = x, width = w,
                    colors = liveCellColors(focused = true, idle = guideSurface()),
                    focused = true, progress = null, continuesLeft = false
                )
            }
        }
    }
}

/** A row's shows inside the time window, and the gaps between them (nothing listed). */
private class RowLayout(val visible: List<EpgProgram>, val gaps: List<Pair<Long, Long>>)

private fun layOutRow(programs: List<EpgProgram>, windowStart: Long, windowEnd: Long): RowLayout {
    val visible = programs.filter { it.stopMs > windowStart && it.startMs < windowEnd }
    if (visible.isEmpty()) return RowLayout(visible, emptyList())
    val gaps = ArrayList<Pair<Long, Long>>()
    var cursor = windowStart
    for (p in visible.sortedBy { it.startMs }) {
        if (p.startMs - cursor > 60_000L) gaps += cursor to p.startMs
        cursor = maxOf(cursor, p.stopMs)
    }
    if (windowEnd - cursor > 60_000L) gaps += cursor to windowEnd
    return RowLayout(visible, gaps)
}

/**
 * The shows part of a guide row. The guide measures its width once and hands it to every row;
 * measuring inside each row (BoxWithConstraints) costs an extra layout pass per row, which made
 * scrolling the guide heavier on slower boxes. Measured here only until the guide's width is known.
 */
@Composable
private fun ProgramArea(width: Dp?, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.(Dp) -> Unit) {
    if (width != null && width > 0.dp) Box(modifier) { content(width) }
    else BoxWithConstraints(modifier) { content(maxWidth) }
}

@Composable
private fun ProgramBlock(
    title: String,
    subtitle: String?,
    x: Dp,
    width: Dp,
    colors: LiveCellColors,
    focused: Boolean,
    progress: Float?,
    continuesLeft: Boolean,
    /** On live (sports, events): a red LIVE tag before the title. */
    liveTag: Boolean = false,
    /** A new episode: a NEW tag after the title. */
    newTag: Boolean = false,
    /** Short episode number ("S2 E14"), shown after the title when there's room. */
    episode: String? = null,
    /** You've set a reminder for it: a bell. */
    reminder: Boolean = false,
    /** Already shown, and the channel has catch-up: a replay symbol. */
    catchup: Boolean = false,
    /** Being recorded: a red dot before the title. */
    recording: Boolean = false
) {
    val shape = RoundedCornerShape(liveCorner())
    Box(
        modifier = Modifier
            .offset(x = x)
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 3.dp)
            // A soft glass edge on every tile (not focused ones only), to match the bar and header.
            .glassTile(colors.background, if (colors.border == Color.Transparent) GuideGlassEdge else colors.border, shape, clipChildren = progress != null)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (recording && width > 40.dp) {
                    Box(Modifier.size(gdp(9f)).clip(RoundedCornerShape(50)).background(LIVE_RED))
                    Spacer(Modifier.width(6.dp))
                }
                if (liveTag && width > 90.dp) {
                    LiveTag("LIVE", LIVE_RED, Color.White)
                    Spacer(Modifier.width(6.dp))
                }
                // The focused program scrolls when its title doesn't fit, like TiviMate.
                LiveText(
                    (if (continuesLeft) "‹ " else "") + title,
                    modifier = Modifier.weight(1f, fill = false),
                    color = colors.text,
                    size = gsp(13f),
                    marquee = focused
                )
                // Extras only where there's room, so short shows keep their title.
                if (width > 150.dp) {
                    episode?.let {
                        Spacer(Modifier.width(6.dp))
                        LiveText(it, color = colors.text.copy(alpha = 0.6f), size = gsp(11f))
                    }
                    if (newTag) {
                        Spacer(Modifier.width(6.dp))
                        LiveTag("NEW", NuvioTheme.colors.Secondary, NuvioTheme.colors.OnSecondary)
                    }
                }
                if (reminder && width > 60.dp) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Notifications, contentDescription = "Reminder set", tint = colors.text, modifier = Modifier.size(gdp(13f)))
                }
                if (catchup && width > 60.dp) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.History, contentDescription = "Catch-up", tint = colors.text.copy(alpha = 0.8f), modifier = Modifier.size(gdp(13f)))
                }
            }
            subtitle?.let {
                LiveText(
                    it,
                    modifier = Modifier.fillMaxWidth(),
                    // Dimmer than the title, so the times sit back; a little brighter on the
                    // highlighted show so they stay readable on a solid highlight.
                    color = colors.text.copy(alpha = if (focused) 0.6f else 0.42f),
                    size = gsp(11f),
                    marquee = focused
                )
            }
        }
        progress?.let {
            // Inside the outline (which is 2 dp wide), not over it; the bottom corners follow the tile's.
            val inner = (liveCorner() - 2.dp).coerceAtLeast(0.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 2.dp, end = 2.dp, bottom = 2.dp)
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(bottomStart = inner, bottomEnd = inner))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(it)
                        .fillMaxHeight()
                        .background(if (focused) colors.text.copy(alpha = 0.8f) else NuvioTheme.colors.Secondary.copy(alpha = 0.9f))
                )
            }
        }
    }
}

/** Every other "nothing to show" state in the guide, in the launcher's one empty-state style. */
/** Paper "Live TV v3 · Guide (loading)": the launcher's rounded loader with one short line. */
@Composable
private fun GuideLoading(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(bottom = 36.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        com.nuvio.tv.ui.components.LoadingIndicator()
        Spacer(Modifier.height(14.dp))
        GuideText(text, FranklinTheme.typography.rowTitle, NuvioTheme.colors.TextSecondary)
    }
}

@Composable
private fun EmptyGuideMessage(title: String, body: String?, action: String?) {
    FranklinEmptyState(
        title = title,
        message = listOfNotNull(body, action).joinToString("\n").ifBlank { null },
        modifier = Modifier.fillMaxSize()
    )
}

// ==================================================================== manage groups

/**
 * Manage visibility / Reorder groups (from a group's menu): every group in one list, in a panel
 * over the guide, with the same tiles as the channel rows.
 *
 * Visibility ([hiddenPending] non-null): OK shows or hides the group, Left hides all, Right shows
 * all, Back saves. Reorder ([reorderMode]): OK picks a group up or puts it down, Up / Down move
 * it, Left / Right send it to the top / bottom, holding OK ticks several to move together, Back
 * saves. The highlight stays in the panel until then.
 */
@Composable
private fun GroupManagePanel(
    groups: List<ChannelGroup>,
    selectedId: String,
    showCounts: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    reorderingId: String? = null,
    /** Reorder groups is open (with or without a group in hand). */
    reorderMode: Boolean = reorderingId != null,
    /** With no group in hand: the group to keep highlighted (after a move to the top or bottom). */
    reorderFocusId: String? = null,
    onReorderOk: (String) -> Unit = {},
    onReorderTick: (String) -> Unit = {},
    /** Left (true) / Right (false): to the top / bottom; the highlighted group's id. */
    onReorderEnds: (Boolean, String?) -> Unit = { _, _ -> },
    onReorderMove: (Int) -> Unit = {},
    onReorderDone: () -> Unit = {},
    /** Non-null while managing group visibility: the groups set to hidden. */
    hiddenPending: Set<String>? = null,
    onToggleGroupVisible: (String) -> Unit = {},
    onHideAllGroups: () -> Unit = {},
    onShowAllGroups: () -> Unit = {},
    onVisibilityDone: () -> Unit = {},
    /** Managing visibility: the group the highlight is on. */
    onVisibilityFocus: (String) -> Unit = {},
    /** Put the highlight on this group, scrolled into view first (the number makes each ask new). */
    jumpTo: Pair<String, Int>? = null,
    /** Done with [jumpTo] (so it doesn't jump again). */
    onJumped: () -> Unit = {},
    /** Height of a group tile: the same as a channel tile. */
    tileHeight: Dp = 32.dp
) {
    var focusedGroupId by remember { mutableStateOf<String?>(null) }
    val stepping = remember { BooleanArray(1) }
    val stepScope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val rowKeys = groups.map { it.id }
    // One focus requester per row, so the row number below can put the highlight on any row.
    val rowRequesters = remember { HashMap<String, FocusRequester>() }
    fun requesterFor(key: String): FocusRequester = rowRequesters.getOrPut(key) { FocusRequester() }
    val currentRowKeys = androidx.compose.runtime.rememberUpdatedState(rowKeys)
    LaunchedEffect(jumpTo) {
        val id = jumpTo?.first ?: return@LaunchedEffect
        delay(80) // a menu or question closing hands the focus back first
        val at = currentRowKeys.value.indexOf(id)
        if (at < 0) runCatching { focusRequester.requestFocus() }
        else {
            if (listState.layoutInfo.visibleItemsInfo.none { it.key == id }) runCatching { listState.scrollToItem((at - 3).coerceAtLeast(0)) }
            androidx.compose.runtime.withFrameNanos { }
            focusedGroupId = id
            if (runCatching { requesterFor(id).requestFocus() }.isFailure) runCatching { focusRequester.requestFocus() }
        }
        // Last: clearing it ends this effect.
        onJumped()
    }
    /**
     * Up / Down through the groups the way the channel list does it (`moveRow`): one press moves
     * one row, the list is moved by whole rows only when that row isn't wholly on screen, and
     * the highlight is then put on that row. At either end of the list it stops.
     */
    fun stepGroup(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val down = e.key == Key.DirectionDown
        val at = focusedGroupId?.let { rowKeys.indexOf(it) } ?: -1
        if (at < 0) return true
        val to = at + if (down) 1 else -1
        if (to < 0 || to > rowKeys.lastIndex) return true // the ends of the list
        if (stepping[0]) return true
        val dir = if (down) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up
        fun focusRow() {
            if (runCatching { requesterFor(rowKeys[to]).requestFocus() }.isFailure) focusManager.moveFocus(dir)
        }
        val info = listState.layoutInfo
        val full = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
        val first = full.firstOrNull()?.index
        val last = full.lastOrNull()?.index
        // The row number moves at once, so a quick second press carries on from here.
        focusedGroupId = rowKeys[to]
        if (first != null && last != null && to in first..last) {
            focusRow() // wholly on screen already: just the highlight moves, nothing scrolls
            return true
        }
        stepping[0] = true
        stepScope.launch {
            try {
                if (first == null || last == null || to < first) listState.scrollToItem(to)
                else listState.scrollToItem((to - (last - first)).coerceAtLeast(0))
                androidx.compose.runtime.withFrameNanos { }
                focusRow()
            } finally {
                stepping[0] = false
            }
        }
        return true
    }
    // OK held down in Reorder groups (a tick, not a pick): its release is swallowed.
    var okHeld by remember { mutableStateOf(false) }
    // Hide groups / Reorder groups: Back saves (the remote's Back reaches back callbacks only).
    BackHandler(enabled = hiddenPending != null || reorderMode) {
        if (hiddenPending != null) onVisibilityDone() else onReorderDone()
    }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(260.dp)
            .glass(guideInfoGlass("darker"), RoundedCornerShape(20.dp))
            .padding(8.dp)
            .onPreviewKeyEvent { e ->
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (hiddenPending != null) {
                    // Manage visibility: OK toggles, Left hides all, Right shows all, Back saves.
                    return@onPreviewKeyEvent when {
                        isOk && e.type == KeyEventType.KeyUp -> { focusedGroupId?.let(onToggleGroupVisible); true }
                        isOk -> true
                        e.type != KeyEventType.KeyDown -> e.key == Key.Back || e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                        e.key == Key.DirectionLeft -> { onHideAllGroups(); true }
                        e.key == Key.DirectionRight -> { onShowAllGroups(); true }
                        e.key == Key.Back -> { onVisibilityDone(); true }
                        e.key == Key.DirectionUp || e.key == Key.DirectionDown -> stepGroup(e)
                        else -> false
                    }
                }
                if (!reorderMode) return@onPreviewKeyEvent false
                // Reorder groups. A group in hand: Up/Down move it. Otherwise Up/Down choose.
                // Left / Right: to the top / bottom. OK: pick up / put down. Hold OK: tick
                // several to move together. Back: save.
                if (isOk) {
                    if (e.type == KeyEventType.KeyDown) {
                        if (e.nativeKeyEvent.repeatCount == 1) { okHeld = true; focusedGroupId?.let(onReorderTick) }
                    } else if (e.type == KeyEventType.KeyUp) {
                        if (!okHeld) (reorderingId ?: focusedGroupId)?.let(onReorderOk)
                        okHeld = false
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.DirectionUp -> if (reorderingId != null) { onReorderMove(-1); return@onPreviewKeyEvent true } else return@onPreviewKeyEvent stepGroup(e)
                    Key.DirectionDown -> if (reorderingId != null) { onReorderMove(1); return@onPreviewKeyEvent true } else return@onPreviewKeyEvent stepGroup(e)
                    Key.DirectionLeft -> { onReorderEnds(true, focusedGroupId); return@onPreviewKeyEvent true }
                    Key.DirectionRight -> { onReorderEnds(false, focusedGroupId); return@onPreviewKeyEvent true }
                    Key.Back -> { onReorderDone(); return@onPreviewKeyEvent true }
                    else -> Unit
                }
                e.key == Key.Back || e.key == Key.DirectionLeft || e.key == Key.DirectionRight ||
                    e.key == Key.DirectionUp || e.key == Key.DirectionDown
            }
    ) {
        // The app's own scrolling for a highlighted item is switched off: the list is moved only
        // by `stepGroup` / the code above, in whole rows, exactly like the channel list.
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoBringIntoView
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(groups, key = { it.id }) { g ->
                val selected = g.id == selectedId
                val moving = g.id == reorderingId
                val requester = when {
                    reorderingId != null -> moving
                    reorderMode -> g.id == (reorderFocusId ?: selectedId)
                    else -> g.id == (if (groups.any { it.id == selectedId }) selectedId else groups.firstOrNull()?.id)
                }
                GroupItem(
                    tileHeight = tileHeight,
                    group = g,
                    selected = selected || moving,
                    showCount = showCounts,
                    moving = moving,
                    visible = hiddenPending?.let { g.id !in it },
                    modifier = Modifier.focusRequester(requesterFor(g.id))
                        .then(if (requester) Modifier.focusRequester(focusRequester) else Modifier),
                    onFocused = {
                        focusedGroupId = g.id
                        if (hiddenPending != null) onVisibilityFocus(g.id)
                    },
                    onClick = { if (hiddenPending != null) onToggleGroupVisible(g.id) },
                    onLongClick = null
                )
            }
        }
        }
    }
}

/** Never scrolls a list to show the highlighted item; the list's own code does that, in whole rows. */
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object NoBringIntoView : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GroupItem(
    tileHeight: Dp = 32.dp,
    group: ChannelGroup,
    selected: Boolean,
    showCount: Boolean,
    moving: Boolean = false,
    visible: Boolean? = null,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(liveCorner())
    // Tiles like the channel rows; the group on screen is tinted, with a thin accent outline.
    val colors = liveCellColors(
        focused = focused,
        idle = if (selected) NuvioTheme.colors.FocusBackground else guideSurface(),
        idleText = if (selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(tileHeight)
            .clip(shape)
            .background(colors.background)
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> colors.border
                    selected -> NuvioTheme.colors.Secondary.copy(alpha = 0.8f)
                    else -> GuideGlassEdge
                },
                shape
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp))
        LiveText(
            group.title,
            modifier = Modifier.weight(1f),
            color = colors.text,
            size = gsp(14f),
            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            marquee = focused
        )
        if (visible != null) {
            Icon(
                imageVector = if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = if (visible) "Shown" else "Hidden",
                tint = when {
                    focused -> colors.text.copy(alpha = if (visible) 1f else 0.6f)
                    visible -> NuvioTheme.colors.Secondary
                    else -> NuvioTheme.colors.TextTertiary
                },
                modifier = Modifier.size(gdp(16f))
            )
        } else if (group.locked) {
            Icon(Icons.Default.Lock, contentDescription = "Locked", tint = focusedSecondaryTextColor(focused), modifier = Modifier.size(gdp(14f)))
        } else if (moving) {
            LiveText("⇅", color = colors.text, size = gsp(16f), weight = FontWeight.Bold)
        } else {
            // A favorite group's star, beside its count.
            if (group.favorite) {
                Icon(
                    Icons.Default.Star, contentDescription = null,
                    tint = if (focused) colors.text else NuvioTheme.colors.Secondary,
                    modifier = Modifier.size(gdp(14f))
                )
            }
            if (showCount) {
                if (group.favorite) Spacer(Modifier.width(6.dp))
                LiveText(group.count.toString(), color = focusedSecondaryTextColor(focused), size = gsp(12f))
            }
        }
    }
}

// ==================================================================== dialogs

@Composable
private fun ChannelContextMenu(
    target: MenuTarget,
    channelName: String,
    englishEvent: Boolean,
    isFavorite: Boolean,
    inFavoritesGroup: Boolean,
    inRecentGroup: Boolean = false,
    onRemoveRecent: () -> Unit = {},
    now: Long,
    onDismiss: () -> Unit,
    onWatch: () -> Unit,
    onCatchup: (EpgProgram) -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveFavorite: (Int) -> Unit,
    customGroupId: String?,
    onMoveInGroup: (String, Int) -> Unit,
    onRemoveFromGroup: (String) -> Unit,
    onRename: () -> Unit,
    onChangeEpg: () -> Unit,
    onChangeLogo: () -> Unit,
    onRenumber: () -> Unit,
    onHide: () -> Unit,
    canReorder: Boolean,
    onReorder: () -> Unit,
    onCopy: () -> Unit,
    /** Copy several channels of this group to another group at once. */
    onCopyMany: () -> Unit,
    isCopyHere: Boolean,
    onRemoveCopy: () -> Unit,
    onManageVisibility: () -> Unit,
    /** Pick favorites in this group (several at once). */
    onPickFavorites: () -> Unit,
    onHideGroup: () -> Unit,
    onProgramInfo: () -> Unit,
    /** Back from Program info: open with Program info highlighted. */
    focusProgramInfo: Boolean = false,
    streamProgram: EpgProgram?,
    onFindInNuvio: (EpgProgram) -> Unit,
    reminderSet: Boolean = false,
    onRemind: (EpgProgram) -> Unit = {},
    /** "Record" / "Cancel recording" / "Stop recording" / "Save to Recordings", or null. */
    recordLabel: String? = null,
    onRecord: (EpgProgram) -> Unit = {},
    /** "Record series" / "Stop recording series", or null. */
    seriesLabel: String? = null,
    onSeries: (EpgProgram) -> Unit = {},
    /** "Record new episodes only" (offered next to "Record series"). */
    onSeriesNew: (EpgProgram) -> Unit = {},
    /** The show on now can be restarted (catch-up channel). */
    canRestart: Boolean = false,
    restartLabel: String = "Watch from the beginning",
    onRestart: () -> Unit = {},
    /** Record a time you pick (channels with no listings: PPV events…). */
    onScheduleRecording: () -> Unit = {},
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onGuideDisplay: () -> Unit,
    onSettings: () -> Unit
) {
    val first = remember { FocusRequester() }
    val infoItem = remember { FocusRequester() }
    val ch = target.channel
    val program = target.block?.program
    val generated = program?.channelNameSchedule != null
    val canCatchup = program != null && program.stopMs <= now && CatchupUrlBuilder.isAvailable(ch, program, now)
    // The Calendar's bell: follow this show, or put this movie's airing on the Calendar.
    val bell = if (generated) null else com.nuvio.tv.livetv.calendar.rememberLiveBell(program ?: streamProgram, ch)
    LiveDialog(onDismiss = onDismiss, width = 460.dp) {
        LiveText("${ch.number}  $channelName", size = 20.sp, weight = FontWeight.Bold)
        LiveText(ch.group, color = NuvioTheme.colors.TextSecondary, size = 13.sp)
        Spacer(Modifier.height(14.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item { MenuHeader("Watch", first = true) }
            item { MenuItem("Watch full screen", Modifier.focusRequester(first), onWatch) }
            item { MenuItem("Add to Multiview", onClick = { com.nuvio.tv.livetv.multiview.MultiviewQueue.addAndAnnounce(ch.key); onDismiss() }) }
            // On now, with catch-up or a recording running: start it over (right under Watch).
            if (!generated && canRestart && (program == null || (now >= program.startMs && now < program.stopMs))) item {
                MenuItem(restartLabel, onClick = onRestart)
            }
            if (canCatchup) item { MenuItem("Play from archive: ${titleMarks(program!!.titleForGuide(englishEvent)).title}", onClick = { onCatchup(program!!) }) }
            if (program != null || streamProgram != null) {
                item { MenuHeader("This show") }
                if (program != null) item { MenuItem("Program info", Modifier.focusRequester(infoItem), onClick = onProgramInfo) }
                if (bell != null) item { MenuItem(bell.label, onClick = { bell.toggle(); onDismiss() }) }
                if (streamProgram != null) {
                    item { MenuItem("Find & stream \"${titleMarks(streamProgram.titleForGuide(englishEvent)).title}\" in your add-ons", onClick = { onFindInNuvio(streamProgram) }) }
                }
                // Upcoming show: Remind me (or Cancel reminder), right in the long-press menu.
                if (!generated && program != null && program.startMs > now) item {
                    MenuItem(if (reminderSet) "Cancel reminder" else "Remind me", onClick = { onRemind(program) })
                }
            }
            item { MenuHeader("Record") }
            if (program != null && recordLabel != null) item { MenuItem(recordLabel, onClick = { onRecord(program) }) }
            if (program != null && seriesLabel != null) item { MenuItem(seriesLabel, onClick = { onSeries(program) }) }
            if (program != null && seriesLabel == "Record series") item { MenuItem("Record new episodes only", onClick = { onSeriesNew(program) }) }
            item { MenuItem("Schedule a recording…", onClick = onScheduleRecording) }
            item { MenuHeader("Favorites & groups") }
            if (inRecentGroup) item { MenuItem("Remove from recently watched", onClick = onRemoveRecent) }
            item { MenuItem(if (isFavorite) "Remove from favorites" else "Add to favorites", onClick = onToggleFavorite) }
            if (!inFavoritesGroup) item { MenuItem("Pick favorites in this group…", onClick = onPickFavorites) }
            if (isFavorite && inFavoritesGroup) {
                item { MenuItem("Move up in favorites", onClick = { onMoveFavorite(-1) }) }
                item { MenuItem("Move down in favorites", onClick = { onMoveFavorite(1) }) }
            }
            if (customGroupId != null) {
                item { MenuItem("Move up in this group", onClick = { onMoveInGroup(customGroupId, -1) }) }
                item { MenuItem("Move down in this group", onClick = { onMoveInGroup(customGroupId, 1) }) }
                item { MenuItem("Remove from this group", onClick = { onRemoveFromGroup(customGroupId) }) }
            }
            item { MenuItem("Copy to group…", onClick = onCopy) }
            item { MenuItem("Copy several to group…", onClick = onCopyMany) }
            if (isCopyHere) item { MenuItem("Remove copy from this group", onClick = onRemoveCopy) }
            item { MenuHeader("Edit channel") }
            item { MenuItem("Rename channel…", onClick = onRename) }
            item { MenuItem("Change channel number…", onClick = onRenumber) }
            item { MenuItem("Assign EPG…", onClick = onChangeEpg) }
            item { MenuItem("Change logo…", onClick = onChangeLogo) }
            item { MenuHeader("Hide & arrange") }
            item { MenuItem("Hide channel", onClick = onHide) }
            item { MenuItem("Hide group \"${ch.group}\"", onClick = onHideGroup) }
            item { MenuItem("Manage visibility…", onClick = onManageVisibility) }
            if (canReorder) item { MenuItem("Reorder channels…", onClick = onReorder) }
            item { MenuHeader("Guide") }
            item { MenuItem("Update playlists & EPG", onClick = onRefresh) }
            item { MenuItem("Guide display (info panel, preview)…", onClick = onGuideDisplay) }
            item { MenuItem("Live TV settings…", onClick = onSettings) }
        }
    }
    LaunchedEffect(Unit) {
        delay(60)
        val onInfo = focusProgramInfo && program != null
        runCatching { (if (onInfo) infoItem else first).requestFocus() }.onFailure { runCatching { first.requestFocus() } }
    }
}

private data class EpgRow(
    val source: com.nuvio.tv.livetv.model.EpgSourceChannels,
    val entry: com.nuvio.tv.livetv.model.EpgChannelEntry
)

/**
 * "Assign EPG" panel. Styled like Nuvio's own side menu (floating rounded panel, pill-shaped
 * items, accent for the current choice) and laid out like TiviMate's: every loaded guide's
 * channels in one alphabetical list with the source underneath, opened at the current pick or
 * where this channel's name would be. Buttons: Search, Filter by guide, Find, Automatic.
 */
@Composable
private fun EpgSidePanel(
    channel: LiveChannel,
    sources: List<com.nuvio.tv.livetv.model.EpgSourceChannels>,
    current: com.nuvio.tv.livetv.model.EpgAssignment?,
    automatic: com.nuvio.tv.livetv.model.EpgAssignment?,
    loading: Boolean,
    statusMessage: String?,
    unassignedOnly: Boolean,
    onToggleUnassigned: () -> Unit,
    onFullScan: () -> Unit,
    modifier: Modifier,
    onPick: (com.nuvio.tv.livetv.model.EpgSourceChannels, com.nuvio.tv.livetv.model.EpgChannelEntry) -> Unit,
    onUnassign: () -> Unit,
    /** Left from the list: back to the guide's channels (the panel stays open). */
    onLeft: () -> Unit = {},
    /** Goes up when the guide asks the panel to take the highlight (Right from the channels). */
    focusTick: Int = 0
) {
    var query by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    val seed = remember(channel.key) { epgSearchSeed(channel.name) }

    // The list is put together away from the screen: with big guides (tens of thousands of
    // channels) filtering and sorting it here made Assign EPG slow to open and to search. The
    // previous list stays up while a new search is worked out; null until the first one is ready.
    var rowsReady by remember { mutableStateOf<List<EpgRow>?>(null) }
    LaunchedEffect(sources, query, sourceFilter, unassignedOnly, current) {
        rowsReady = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val words = query.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }
        sources.asSequence()
            .filter { sourceFilter == null || it.sourceId == sourceFilter }
            .flatMap { src ->
                src.channels.asSequence()
                    .filter { e ->
                        // Unassigned: guide channels not feeding any playlist channel yet
                        // (this channel's own pick stays visible).
                        !unassignedOnly || e.id !in src.usedIds ||
                            (current != null && current.sourceId == src.sourceId && current.xmltvId == e.id)
                    }
                    .map { EpgRow(src, it) }
            }
            .filter { r ->
                words.isEmpty() || (r.entry.names + r.entry.id).joinToString(" ").lowercase().let { h -> words.all { it in h } }
            }
            // Each name lowered once, not on every comparison.
            .map { it to it.entry.displayName.lowercase() }
            .sortedWith(compareBy<Pair<EpgRow, String>>({ it.second }, { it.first.source.label }))
            .map { it.first }
            .toList()
        }
    }
    val rows = rowsReady ?: emptyList()

    fun anchorIndex(): Int {
        if (rows.isEmpty()) return 0
        (current ?: automatic)?.let { a ->
            val i = rows.indexOfFirst { it.source.sourceId == a.sourceId && it.entry.id == a.xmltvId }
            if (i >= 0) return i
        }
        // The closest name (or id): the same name ignoring case, spaces, symbols, "BR:", "HD"
        // and ".br" first, then the longest shared start. Only then alphabetical.
        epgClosestRow(rows.map { it.entry }, channel.name, channel.tvgName)?.let { return it }
        val key = seed.lowercase()
        val i = rows.indexOfFirst { it.entry.displayName.lowercase() >= key }
        return if (i >= 0) i else rows.lastIndex
    }

    val listState = rememberLazyListState()
    var focusIndex by remember { mutableIntStateOf(-1) }
    val itemFocus = remember { FocusRequester() }
    val buttonsFocus = remember { FocusRequester() }
    val chipsFocus = remember { FocusRequester() }
    val panelScope = rememberCoroutineScope()
    // Where the highlight is: in this panel, or back on the guide's channels.
    var panelFocused by remember { mutableStateOf(false) }
    var initialFocusDone by remember { mutableStateOf(false) }

    /** Into the list: the remembered row if it's on screen, otherwise the first one showing. */
    fun focusList() {
        if (rows.isEmpty()) return
        panelScope.launch {
            val visible = listState.layoutInfo.visibleItemsInfo.map { it.index }
            if (focusIndex !in visible) {
                if (visible.isEmpty()) listState.scrollToItem(0)
                focusIndex = visible.firstOrNull() ?: 0
            }
            repeat(2) { androidx.compose.runtime.withFrameNanos { } }
            runCatching { itemFocus.requestFocus() }
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick == 0) return@LaunchedEffect
        delay(40)
        runCatching { itemFocus.requestFocus() }.onFailure { runCatching { buttonsFocus.requestFocus() } }
    }
    var jumpToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(rowsReady, jumpToken) {
        // Not put together yet: wait (focus goes in once the list is there).
        if (rowsReady == null) return@LaunchedEffect
        // Worked out away from the screen: with a big guide, finding the closest name went through
        // every guide channel and froze the app until Android closed it.
        val idx = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { anchorIndex() }
        focusIndex = idx
        // Only takes the highlight when it opens, or while you're already in the panel: picking
        // a guide channel changes this list too, and that used to pull the highlight back in
        // here right after it had gone back to the guide.
        val takeFocus = panelFocused || !initialFocusDone
        initialFocusDone = true
        if (rows.isNotEmpty()) {
            listState.scrollToItem((idx - 4).coerceAtLeast(0))
            repeat(2) { androidx.compose.runtime.withFrameNanos { } }
            if (takeFocus) runCatching { itemFocus.requestFocus() }
        } else if (takeFocus) {
            runCatching { buttonsFocus.requestFocus() }
        }
    }

    // Opens like Nuvio's menu: a quick fade and scale from its corner.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(260),
        label = "epgPanel"
    )

    // Panel surface: a full-height sheet on the theme's background (it carries its tint), like
    // the rest of the guide.
    Column(
        modifier = modifier
            .onFocusChanged { panelFocused = it.hasFocus }
            .fillMaxHeight()
            .width(440.dp)
            .graphicsLayer {
                alpha = progress
                val sc = 0.92f + 0.08f * progress
                scaleX = sc
                scaleY = sc
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
            }
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = NuvioTheme.spacing.card.outer, vertical = 20.dp)
    ) {
        // Header
        LiveText("Assign EPG", modifier = Modifier.padding(start = 12.dp), size = 24.sp, weight = FontWeight.ExtraBold)
        val filterName = sources.firstOrNull { it.sourceId == sourceFilter }?.name
        // What the channel uses now: your pick, or the automatic match (handy when a channel shows
        // the wrong listings, e.g. a guide's "Programming" placeholder).
        val using = if (current?.isNone == true) "Unassigned: no guide (Automatic puts it back)" else (current ?: automatic)?.let { a ->
            val src = sources.firstOrNull { it.sourceId == a.sourceId }
            val name = src?.channels?.firstOrNull { it.id == a.xmltvId }?.displayName ?: a.xmltvId
            (if (current != null) "Assigned: " else "Automatic: ") + name + (src?.let { " · ${it.label}" } ?: "")
        } ?: "Automatic: no guide found"
        val sub = statusMessage ?: listOfNotNull(
            channel.name,
            using,
            if (unassignedOnly) "Unassigned channels" else null,
            filterName,
            query.takeIf { it.isNotBlank() }?.let { "\"$it\"" }
        ).joinToString("  ·  ")
        LiveText(sub, modifier = Modifier.padding(start = 12.dp, top = 2.dp), color = NuvioTheme.colors.TextSecondary, size = 13.sp, marquee = true)
        Spacer(Modifier.height(14.dp))

        // Buttons, as pills like Nuvio's menu items
        val buttons = listOf<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>>(
            Triple(Icons.Default.Search, "Search") { searchOpen = true },
            // Toggles the guide's channel list and this list between everything and unassigned only.
            Triple(Icons.Default.FilterAlt, if (unassignedOnly) "All channels" else "Unassigned") { onToggleUnassigned() },
            Triple(Icons.Default.Refresh, "Full scan") { onFullScan() },
            Triple(Icons.Default.LinkOff, if (current?.isNone == true) "Automatic" else "Unassign") { onUnassign() }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            buttons.forEachIndexed { i, (icon, label, action) ->
                EpgPanelButton(
                    icon = icon,
                    label = label,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (i == 0) Modifier.focusRequester(buttonsFocus) else Modifier)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                // Keep the highlight inside the panel.
                                e.key == Key.DirectionLeft && i == 0 -> true
                                e.key == Key.DirectionRight && i == buttons.lastIndex -> true
                                e.key == Key.DirectionUp -> true
                                // Down: to the guide choices, or straight to the list. (Left to
                                // itself, Down could land on the guide behind the panel.)
                                e.key == Key.DirectionDown -> {
                                    if (sources.size > 1) runCatching { chipsFocus.requestFocus() } else focusList()
                                    true
                                }
                                else -> false
                            }
                        },
                    onClick = action
                )
            }
        }
        // Which guide to pick from: one tap per guide (with how many channels each has).
        if (sources.size > 1) {
            Spacer(Modifier.height(8.dp))
            val chips = listOf<Pair<String?, String>>(null to "All guides") +
                sources.map { it.sourceId to "${it.name} (${it.channels.size})" }
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(chips, key = { _, c -> c.first ?: "__all__" }) { i, (id, label) ->
                    EpgPanelButton(
                        icon = if (id == sourceFilter) Icons.Default.Check else Icons.Default.Tv,
                        label = label,
                            modifier = Modifier
                            .widthIn(min = 104.dp)
                            .then(if (i == 0) Modifier.focusRequester(chipsFocus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    e.key == Key.DirectionLeft && i == 0 -> true
                                    e.key == Key.DirectionRight && i == chips.lastIndex -> true
                                    e.key == Key.DirectionUp -> { runCatching { buttonsFocus.requestFocus() }; true }
                                    e.key == Key.DirectionDown -> { focusList(); true }
                                    else -> false
                                }
                            },
                        onClick = { sourceFilter = id }
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NuvioTheme.colors.Border.copy(alpha = 0.5f))
        )
        Spacer(Modifier.height(8.dp))

        if (rows.isEmpty()) {
            LiveText(
                when {
                    loading && sources.isEmpty() -> "Guides are still loading…"
                    rowsReady == null && sources.isNotEmpty() -> "Loading guide channels…"
                    sources.isEmpty() -> "No guides loaded. Add an EPG source in Live TV settings."
                    else -> "No guide channels match."
                },
                modifier = Modifier.padding(12.dp),
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 3
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        // Up from the top row: back to the guide choices / buttons (not the guide).
                        Key.DirectionUp -> if (focusIndex <= 0) {
                            runCatching { if (sources.size > 1) chipsFocus.requestFocus() else buttonsFocus.requestFocus() }
                            true
                        } else false
                        // Left: back to the guide's channels, to pick the next one.
                        Key.DirectionLeft -> { onLeft(); true }
                        // Right: up to the buttons (Search first).
                        Key.DirectionRight -> { runCatching { buttonsFocus.requestFocus() }; true }
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            // Some guides list the same channel id twice: index keeps the keys unique.
            itemsIndexed(rows, key = { i, r -> r.source.sourceId + "|" + r.entry.id + "|" + i }) { index, r ->
                val selected = current != null && current.sourceId == r.source.sourceId && current.xmltvId == r.entry.id
                EpgPanelRow(
                    row = r,
                    selected = selected,
                    modifier = (if (index == focusIndex) Modifier.focusRequester(itemFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) focusIndex = index },
                    onClick = { onPick(r.source, r.entry) }
                )
            }
        }
    }

    if (searchOpen) {
        TextInputDialog(
            title = "Search guide channels",
            initial = query.ifBlank { seed },
            hint = "Channel name or ID",
            confirmLabel = "Search",
            onDismiss = { searchOpen = false },
            onConfirm = { q -> query = q.trim(); searchOpen = false }
        )
    }
    if (filterOpen) {
        ActionMenuDialog(
            title = "Show channels from",
            actions = buildList<Pair<String, () -> Unit>> {
                add(("All guides" + if (sourceFilter == null) "  ✓" else "") to { sourceFilter = null; filterOpen = false })
                sources.forEach { src ->
                    add(("${src.name} · ${src.label} (${src.channels.size})" + if (sourceFilter == src.sourceId) "  ✓" else "") to {
                        sourceFilter = src.sourceId
                        filterOpen = false
                    })
                }
            },
            onDismiss = { filterOpen = false }
        )
    }
}

/** Assign EPG tiles: the guide's own look (theme surface, focus fill and ring). */
@Composable
private fun epgTileColors(focused: Boolean, selected: Boolean): LiveCellColors = liveCellColors(
    focused = focused,
    idle = if (selected) NuvioTheme.colors.FocusBackground else guideSurface(),
    idleText = NuvioTheme.colors.TextPrimary
)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EpgPanelRow(row: EpgRow, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = epgTileColors(focused, selected)
    val shape = RoundedCornerShape(liveCorner())
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.background)
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> colors.border
                    selected -> NuvioTheme.colors.Secondary.copy(alpha = 0.8f)
                    else -> Color.Transparent
                },
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The guide channel's logo first (or an empty space, so names line up).
        Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
            if (!row.entry.icon.isNullOrBlank()) ChannelLogo(row.entry.icon, 26.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LiveText(
                row.entry.displayName,
                color = colors.text,
                size = 15.sp,
                weight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                marquee = focused
            )
            LiveText(row.source.label, color = focusedSecondaryTextColor(focused), size = 12.sp)
        }
        // The guide channel in use: a tag on the right.
        if (selected) {
            Spacer(Modifier.width(8.dp))
            LiveTag("IN USE", NuvioTheme.colors.Secondary, NuvioTheme.colors.OnSecondary)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EpgPanelButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val colors = epgTileColors(focused, selected = false)
    val shape = RoundedCornerShape(liveCorner())
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.background)
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.border else NuvioTheme.colors.Border, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = colors.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        LiveText(label, color = colors.text, size = 12.sp)
    }
}

private const val EPG_PICKER_LIMIT = 300

// Made once: making a pattern is slow, and these run for every guide channel.
private val EPG_KEY_PREFIX = Regex("""^[a-z]{2,3}\s*[:|]\s*""")
private val EPG_KEY_BRACKETS = Regex("""\[.*?]|\(.*?\)""")
private val EPG_KEY_QUALITY = Regex("""\b(fhd|uhd|hd|sd|4k|8k|hevc|h265|h264|1080p|720p|backup|raw)\b""")
private val EPG_KEY_COUNTRY = Regex("""(\.(com|co|net|tv))?\.[a-z]{2}$""")

/** A name or guide id reduced for comparing: "BR: Globo SP FHD" and "GloboSP.br" -> "globosp". */
private fun epgKey(s: String): String = s.lowercase().trim()
    .replace(EPG_KEY_PREFIX, "")
    .replace(EPG_KEY_BRACKETS, " ")
    .replace(EPG_KEY_QUALITY, " ")
    .replace(EPG_KEY_COUNTRY, "")
    .filter { it.isLetterOrDigit() }

/** The guide channel whose name or id is closest to the playlist channel's, or null if none is close. */
internal fun epgClosestRow(entries: List<com.nuvio.tv.livetv.model.EpgChannelEntry>, name: String, tvgName: String?): Int? {
    val keys = listOfNotNull(name, tvgName).map { epgKey(it) }.filter { it.isNotEmpty() }.distinct()
    if (keys.isEmpty()) return null
    var best = -1
    var bestScore = 0
    entries.forEachIndexed { i, e ->
        for (c in (e.names + e.id).map { epgKey(it) }) {
            if (c.isEmpty()) continue
            for (k in keys) {
                val score = if (c == k) 100_000 else {
                    val common = c.commonPrefixWith(k).length
                    if (common < minOf(3, k.length)) 0 else common * 100 - kotlin.math.abs(c.length - k.length)
                }
                if (score > bestScore) { bestScore = score; best = i }
            }
        }
    }
    return best.takeIf { it >= 0 }
}

private fun epgSearchSeed(name: String): String = com.nuvio.tv.livetv.data.ChannelNameCleaner.clean(name)

/** Every word of the query must appear in one of the channel's names or its id. */
private fun filterEpgChannels(
    channels: List<com.nuvio.tv.livetv.model.EpgChannelEntry>,
    query: String
): List<com.nuvio.tv.livetv.model.EpgChannelEntry> {
    val words = query.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }
    if (words.isEmpty()) return channels.take(EPG_PICKER_LIMIT)
    val scored = channels.mapNotNull { c ->
        val haystack = (c.names + c.id).joinToString(" ").lowercase()
        if (words.all { it in haystack }) {
            val exact = c.names.any { it.equals(query.trim(), ignoreCase = true) }
            c to if (exact) 0 else 1
        } else null
    }
    return scored.sortedBy { it.second }.map { it.first }.take(EPG_PICKER_LIMIT)
}

private data class TextPrompt(
    val title: String,
    val initial: String,
    val hint: String,
    val numeric: Boolean = false,
    val onConfirm: (String) -> Unit
)

@Composable
internal fun GroupPickerDialog(
    channel: LiveChannel?,
    groups: List<ChannelGroup>,
    onDismiss: () -> Unit,
    onPick: (ChannelGroup) -> Unit,
    onNewGroup: () -> Unit,
    title: String = "Add \"${channel?.name.orEmpty()}\" to…"
) {
    val first = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss, width = 460.dp) {
        LiveText(title, size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item { MenuItem("+ New group", Modifier.focusRequester(first), onNewGroup) }
            items(groups, key = { it.id }) { g -> MenuItem(g.title, onClick = { onPick(g) }) }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

@Composable
private fun ActionMenuDialog(title: String, actions: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss, width = 420.dp) {
        LiveText(title, size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            actions.forEachIndexed { i, (label, action) ->
                MenuItem(label, if (i == 0) Modifier.focusRequester(first) else Modifier, action)
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

/** The parts of the guide's info panel that can be switched off (⚙ → Guide display). Saved by these names. */
internal object GuideInfoPart {
    const val CHANNEL = "channel"
    const val TAGS = "tags"
    const val TITLE = "title"
    const val TIME = "time"
    const val LEFT = "left"
    const val CATEGORY = "category"
    const val PROGRESS = "progress"
    const val DESCRIPTION = "description"
}

/** A small heading that groups the items under it in a menu. */
@Composable
internal fun MenuHeader(title: String, first: Boolean = false) {
    LiveText(
        title.uppercase(),
        size = 11.sp,
        weight = FontWeight.Bold,
        color = NuvioTheme.colors.TextTertiary,
        modifier = Modifier.padding(start = 14.dp, top = if (first) 0.dp else 12.dp, bottom = 2.dp)
    )
}

@Composable
internal fun MenuItem(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    LiveFocusRow(modifier = modifier.fillMaxWidth(), onClick = onClick) { f ->
        LiveText(label, color = focusedTextColor(f), size = 16.sp)
    }
}

@Composable
private fun ProgramInfoDialog(
    target: MenuTarget,
    channelName: String,
    englishEvent: Boolean,
    now: Long,
    use24h: Boolean,
    showEpisode: Boolean = true,
    onDismiss: () -> Unit,
    onFind: (EpgProgram) -> Unit,
    onWatch: () -> Unit,
    onCatchup: (EpgProgram) -> Unit,
    reminderSet: Boolean = false,
    onRemind: (EpgProgram) -> Unit = {},
    recordLabel: String? = null,
    onRecord: (EpgProgram) -> Unit = {},
    canRestart: Boolean = false,
    onRestart: () -> Unit = {}
) {
    val first = remember { FocusRequester() }
    val block = target.block
    val schedule = block?.program?.channelNameSchedule
    val p = if (schedule == null) rememberShowDetails(target.channel.key, block?.program) else block?.program
    val infoBell = if (schedule == null) com.nuvio.tv.livetv.calendar.rememberLiveBell(p, target.channel) else null
    val scroll = androidx.compose.foundation.rememberScrollState()
    val scope = rememberCoroutineScope()
    val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { (16.sp * 1.3f).toPx() } * 3
    LiveDialog(onDismiss = onDismiss, width = 640.dp) {
      Column(Modifier.dpadScrollsText(scroll, scope, stepPx)) {
        LiveText(p?.infoTitleForGuide(englishEvent) ?: channelName, size = 24.sp, weight = FontWeight.Bold, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        if (block != null) {
            val meta = listOfNotNull(
                "${target.channel.number}  $channelName",
                rememberGuideDayLabels().dayClock(block.startMs, now, use24h) + " – " + formatClock(block.stopMs, use24h),
                p?.episode?.takeIf { showEpisode }, p?.category, schedule?.let { channelNameScheduleLabel(it) }
            ).joinToString("  ·  ")
            LiveText(meta, color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 2)
        }
        Spacer(Modifier.height(12.dp))
        // The whole description, read with Up/Down (Left/Right still move between the buttons).
        ReadableDescription(p?.descriptionText?.takeIf { it.isNotBlank() } ?: "No description available.", scroll, size = 16.sp, maxLines = 12)
        Spacer(Modifier.height(18.dp))
        // Scrolls sideways if the buttons don't all fit.
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())
        ) {
            val live = schedule == null && block != null && now >= block.startMs && now < block.stopMs
            val archive = p != null && p.stopMs <= now && CatchupUrlBuilder.isAvailable(target.channel, p, now)
            val upcoming = schedule == null && p != null && block != null && block.startMs > now
            // For a show that hasn't started, streaming it through Nuvio is the main action.
            if (upcoming) {
                LiveFocusRow(modifier = Modifier.focusRequester(first), onClick = { onFind(p!!) }) { f ->
                    LiveText("Find & stream in Nuvio", color = focusedTextColor(f))
                }
            }
            when {
                live -> LiveFocusRow(modifier = Modifier.focusRequester(first), onClick = onWatch) { f -> LiveText("Watch", color = focusedTextColor(f)) }
                archive -> LiveFocusRow(modifier = Modifier.focusRequester(first), onClick = { onCatchup(p!!) }) { f -> LiveText("Play from archive", color = focusedTextColor(f)) }
                upcoming -> LiveFocusRow(onClick = onWatch) { f -> LiveText("Watch channel now", color = focusedTextColor(f)) }
                else -> LiveFocusRow(modifier = Modifier.focusRequester(first), onClick = onWatch) { f -> LiveText("Watch channel now", color = focusedTextColor(f)) }
            }
            if (schedule == null && p != null && !upcoming) {
                LiveFocusRow(onClick = { onFind(p) }) { f -> LiveText("Find & stream in Nuvio", color = focusedTextColor(f)) }
            }
            // On now, on a catch-up channel: start it over.
            if (schedule == null && p != null && now >= p.startMs && now < p.stopMs && canRestart) {
                LiveFocusRow(onClick = onRestart) { f -> LiveText("Watch from the beginning", color = focusedTextColor(f)) }
            }
            // Reminders: a message a minute before it starts, wherever you are in Nuvio.
            if (p != null && upcoming) {
                LiveFocusRow(onClick = { onRemind(p) }) { f ->
                    LiveText(if (reminderSet) "Cancel reminder" else "Remind me", color = focusedTextColor(f))
                }
            }
            if (p != null && recordLabel != null) {
                LiveFocusRow(onClick = { onRecord(p) }) { f -> LiveText(recordLabel, color = focusedTextColor(f)) }
            }
            // The Calendar's bell (follow this show / put this movie on the Calendar).
            infoBell?.let { b ->
                LiveFocusRow(onClick = b.toggle) { f ->
                    androidx.tv.material3.Icon(
                        if (b.on) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = null, tint = focusedTextColor(f), modifier = Modifier.size(16.dp)
                    )
                    LiveText(if (b.on) (if (b.isMovie) "On your Calendar" else "Bell on") else "Bell", color = focusedTextColor(f))
                }
            }
            LiveFocusRow(onClick = onDismiss) { f -> LiveText("Close", color = focusedTextColor(f)) }
        }
      }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

@Composable
internal fun TextInputDialog(
    title: String,
    initial: String,
    hint: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    numeric: Boolean = false
) {
    var text by remember { mutableStateOf(initial) }
    val fieldFocus = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss) {
        LiveText(title, size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        LiveTextField(value = text, onValueChange = { text = it }, hint = hint, focusRequester = fieldFocus, numeric = numeric, onDone = { onConfirm(text) })
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiveFocusRow(onClick = { onConfirm(text) }) { f -> LiveText(confirmLabel, color = focusedTextColor(f)) }
            LiveFocusRow(onClick = onDismiss) { f -> LiveText(androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.action_cancel), color = focusedTextColor(f)) }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { fieldFocus.requestFocus() } }
}

@Composable
internal fun LiveTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    focusRequester: FocusRequester? = null,
    password: Boolean = false,
    numeric: Boolean = false,
    onDone: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(NuvioTheme.colors.Field)
            .border(2.dp, if (focused) NuvioTheme.colors.FocusRing else Color.Transparent, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) LiveText(hint, color = NuvioTheme.colors.TextTertiary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = NuvioTheme.colors.TextPrimary, fontSize = 16.sp),
            cursorBrush = SolidColor(NuvioTheme.colors.FocusRing),
            visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Done,
                keyboardType = if (numeric) androidx.compose.ui.text.input.KeyboardType.Number
                else androidx.compose.ui.text.input.KeyboardType.Text
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused }
        )
    }
}

/** While Left is held in the guide, one step back through earlier shows per this many ms. */
private const val HELD_STEP_MS = 160L

/** Asks the Live TV guide to go full screen (from the home row, reminders, search…). */
object LiveTvFullscreen {
    /** True while Live TV is full screen (the loading bubble stays out of the way). */
    val active = kotlinx.coroutines.flow.MutableStateFlow(false)
    val requests = kotlinx.coroutines.flow.MutableStateFlow(0)
    var pending by mutableStateOf(false)
    fun request() {
        pending = true
        requests.value++
    }
}

/** An OK arriving this soon after Up/Down is treated as part of that press and ignored. */
private const val OK_WITH_ARROW_MS = 250L

/** OK held this long counts as a long press (also without key repeats, e.g. HDMI-CEC remotes). */
internal const val LONG_PRESS_MS = 550L

/** How tall each channel row is: compact or normal, taller when show times are shown. */
private fun guideRowHeight(s: LiveTvSettings): Dp {
    val h = when (s.effectiveGuideSize) {
        "COMPACT" -> if (s.showProgramTimes) 44.dp else 32.dp
        "LARGE" -> if (s.showProgramTimes) 64.dp else 47.dp
        "XLARGE" -> if (s.showProgramTimes) 76.dp else 56.dp
        else -> if (s.showProgramTimes) 52.dp else 38.dp
    }
    // Two-line channel names need room for two lines of the name.
    if (!s.twoLineChannelNames || !s.showChannelNames) return h
    val twoLineMin = when (s.effectiveGuideSize) {
        "COMPACT" -> 40.dp
        "LARGE" -> 50.dp
        "XLARGE" -> 58.dp
        else -> 44.dp
    }
    return maxOf(h, twoLineMin)
}

/** Guide Size: how much bigger (or smaller) the guide's text is than Standard. */
private fun guideScale(s: LiveTvSettings): Float = when (s.effectiveGuideSize) {
    "COMPACT" -> 0.93f
    "LARGE" -> 1.2f
    "XLARGE" -> 1.4f
    else -> 1f
}

/** The size scale for the guide parts below it (rows, groups); 1 = Standard. */
private val LocalGuideScale = androidx.compose.runtime.compositionLocalOf { 1f }

/** A text size in the guide, grown or shrunk with Guide Size. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun gsp(v: Float): androidx.compose.ui.unit.TextUnit = (v * LocalGuideScale.current).sp

/** An icon or column size in the guide, grown with Guide Size (never smaller than Standard). */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun gdp(v: Float): Dp = (v * LocalGuideScale.current.coerceAtLeast(1f)).dp

/** A launcher type token (FranklinTheme.typography) grown or shrunk with Guide Size. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun gstyle(style: androidx.compose.ui.text.TextStyle): androidx.compose.ui.text.TextStyle {
    val k = LocalGuideScale.current
    if (k == 1f) return style
    return style.copy(
        fontSize = style.fontSize * k,
        lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * k else style.lineHeight
    )
}

/** Paper "Live TV v3 · Guide": every row is a connected group, 3dp apart, 6dp inner corners. */
private val GuideGap = FranklinShapes.GroupGap
private val GuideInnerCorner = FranklinShapes.GroupInnerCorner

/** A small badge in the guide (quality, language): the design system's badge, concentric inside a tile. */
@Composable
private fun GuideBadge(text: String, modifier: Modifier = Modifier, muted: Boolean = false) {
    if (text.isBlank()) return
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .height(18.dp)
            .clip(RoundedCornerShape(FranklinShapes.NestedMinCorner))
            .background(FranklinTheme.colors.surfaceContainerHighest)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.tv.material3.Text(
            text,
            style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (muted) FranklinTheme.colors.onSurfaceVariant else FranklinTheme.colors.onSurface,
            maxLines = 1
        )
    }
}

/** The small outlined badge under a channel's name (Paper "Badge · quality / language"). */
@Composable
private fun GuideCellBadge(text: String, color: Color) {
    GuideText(
        text,
        gstyle(FranklinTheme.typography.monoTag.copy(fontWeight = FontWeight.SemiBold)),
        color,
        Modifier
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp)
    )
}

/** Paper "Live" pill: a red dot and "Live" on a faint red tint. */
@Composable
private fun GuideLivePill() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(LIVE_RED.copy(alpha = 0.16f))
            .border(1.dp, LIVE_RED.copy(alpha = 0.28f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).background(LIVE_RED, RoundedCornerShape(50)))
        Spacer(Modifier.width(5.dp))
        androidx.tv.material3.Text(
            "Live",
            style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
            color = FranklinTheme.colors.onSurface
        )
    }
}

/**
 * Text in the guide in a launcher type token. [marquee] scrolls a line that doesn't fit (the row
 * or show under the cursor), like [LiveText].
 */
@Composable
private fun GuideText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    marquee: Boolean = false
) {
    androidx.compose.material3.Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = if (marquee && maxLines == 1) androidx.compose.ui.text.style.TextOverflow.Clip
            else androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        softWrap = maxLines > 1,
        modifier = if (marquee && maxLines == 1) modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1200) else modifier
    )
}

/** The picture quality to show for a channel: as seen when it last played, else as its name says. */
internal fun guideChannelQuality(measured: String?, channel: LiveChannel): String? =
    measured ?: backupQuality(channel.name) ?: channel.tvgName?.let(::backupQuality)

/** The channel's languages (playlist tvg-language, add-on languages, or a ": English" tag in its name). */
internal fun guideChannelLanguages(channel: LiveChannel): List<String> =
    com.nuvio.tv.livetv.model.GuideChannelLanguages.forFeed(channel.name, channel.group, channel.guideLanguage)
        .filter { it.isNotBlank() && it != com.nuvio.tv.livetv.model.GuideChannelLanguages.UNKNOWN }
        .sorted()

/** How much time the guide shows across: Extra Large shows 1½ hours so short shows' text fits. */
private fun guideWindowMs(s: LiveTvSettings): Long =
    if (s.effectiveGuideSize == "XLARGE") 90L * 60L * 1000L else WINDOW_MS

/** Minutes the guide can be left alone with a channel playing before it goes full screen. */
private const val GUIDE_IDLE_FULL_SCREEN_MINUTES = 2

// ==================================================================== Change Logo

/**
 * "Change Logo" (channel menu): a side panel like Assign EPG with logos for the channel, closest
 * first: the same channel in your other playlists, your guides, then the tv-logos and iptv-org
 * libraries (only their lists are fetched, when this opens; the logos load as you scroll).
 * Search, a logo's address sent from your phone, or back to the channel's own.
 */
@Composable
private fun LogoSidePanel(
    channel: LiveChannel,
    viewModel: LiveTvViewModel,
    modifier: Modifier,
    onDone: () -> Unit,
    /** Left: back to the guide's channels (the panel stays open and follows the highlight). */
    onLeft: () -> Unit = {},
    /** Goes up when the guide asks the panel to take the highlight (Right from the channels). */
    focusTick: Int = 0
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by remember(channel.key) { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var phoneOpen by remember { mutableStateOf(false) }
    var sourcesOpen by remember { mutableStateOf(false) }
    val logoSourcesOff = viewModel.settings.collectAsStateWithLifecycle().value.logoSourcesOff
    var choices by remember { mutableStateOf<List<com.nuvio.tv.livetv.data.LogoChoice>?>(null) }
    var libraryLoading by remember { mutableStateOf(false) }
    val picked = viewModel.hasPickedLogo(channel)
    // Your guides' logos come with their channel lists, read when the panel opens.
    val guideLists by viewModel.epgSources.collectAsStateWithLifecycle()
    LaunchedEffect(channel.key, query, logoSourcesOff, guideLists.isEmpty()) {
        // Your playlists and guides straight away; the libraries' lists may need fetching first.
        choices = null
        choices = viewModel.logoChoices(context, channel, query, withLibrary = false)
        libraryLoading = true
        choices = viewModel.logoChoices(context, channel, query, withLibrary = true)
        libraryLoading = false
    }
    LaunchedEffect(Unit) { viewModel.ensureEpgLists() }

    val listState = rememberLazyListState()
    val buttonsFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val panelScope = rememberCoroutineScope()
    var listHasFocus by remember { mutableStateOf(false) }
    // Each logo's own highlight handle, and which one has it. Up and Down in the list are moved
    // here, one row at a time: left to Android, holding Up raced ahead of the rows being drawn
    // and the highlight jumped out of the panel into the guide behind it.
    val rowFocus = remember { HashMap<Int, FocusRequester>() }
    fun rowRequester(i: Int): FocusRequester = if (i == 0) firstFocus else rowFocus.getOrPut(i) { FocusRequester() }
    var focusIndex by remember { mutableIntStateOf(0) }
    // Came into the list and haven't moved yet: when more logos arrive (the libraries come a
    // moment after your playlists'), the top one stays highlighted. Without this the highlight
    // was left on whichever row it had been on, often the one in use far down the list.
    var holdTop by remember { mutableStateOf(false) }
    /** Where each logo is in the list (headings take places too). */
    val lazyIndexOf = remember(choices) {
        val out = ArrayList<Int>()
        var at = 0
        var last = -1
        choices.orEmpty().forEach { c ->
            if (c.group != last) { last = c.group; at++ }
            out += at
            at++
        }
        out
    }
    fun moveInList(delta: Int) {
        val n = choices?.size ?: 0
        if (n == 0) return
        val target = focusIndex + delta
        if (target < 0) { runCatching { buttonsFocus.requestFocus() }; return }
        if (target >= n) return
        holdTop = false
        focusIndex = target
        panelScope.launch {
            val li = lazyIndexOf.getOrNull(target) ?: return@launch
            val visible = listState.layoutInfo.visibleItemsInfo
            val shown = visible.firstOrNull { it.index == li }
            val fully = shown != null && shown.offset >= listState.layoutInfo.viewportStartOffset &&
                shown.offset + shown.size <= listState.layoutInfo.viewportEndOffset
            if (!fully) {
                // Off screen (or half): bring it in, a row of room above it going up, below going down.
                val firstVisible = visible.firstOrNull()?.index ?: 0
                val lastVisible = visible.lastOrNull()?.index ?: 0
                val rows = (lastVisible - firstVisible).coerceAtLeast(1)
                listState.scrollToItem(if (delta < 0) (li - 1).coerceAtLeast(0) else (li - rows + 2).coerceAtLeast(0))
                androidx.compose.runtime.withFrameNanos { }
            }
            runCatching { rowRequester(target).requestFocus() }
        }
    }
    /**
     * Into the list of logos, on its first one: scrolled to the top first and given a moment to
     * be laid out (asking a row that wasn't laid out yet did nothing, and the highlight stayed
     * stuck on the buttons); then, if that still didn't take, the normal move down.
     */
    fun focusList() {
        if (choices.isNullOrEmpty()) return
        holdTop = true
        focusIndex = 0
        panelScope.launch {
            runCatching { listState.scrollToItem(0) }
            repeat(2) { androidx.compose.runtime.withFrameNanos { } }
            runCatching { firstFocus.requestFocus() }
            androidx.compose.runtime.withFrameNanos { }
            if (!listHasFocus) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
        }
    }
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(choices != null) {
        if (choices == null || initialFocusDone) return@LaunchedEffect
        initialFocusDone = true
        delay(60)
        if (!choices.isNullOrEmpty()) focusList() else runCatching { buttonsFocus.requestFocus() }
    }
    // Another channel picked in the guide: its logos from the top.
    LaunchedEffect(channel.key) { focusIndex = 0; runCatching { listState.scrollToItem(0) } }
    LaunchedEffect(choices) {
        if (holdTop && listHasFocus && !choices.isNullOrEmpty()) focusList()
    }
    // Right from the guide's channels: into the panel (once its logos are there).
    LaunchedEffect(focusTick) {
        if (focusTick == 0) return@LaunchedEffect
        delay(40)
        androidx.compose.runtime.snapshotFlow { choices }.first { it != null }
        if (!choices.isNullOrEmpty()) focusList() else runCatching { buttonsFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(460.dp)
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = NuvioTheme.spacing.card.outer, vertical = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
            Column(Modifier.weight(1f)) {
                LiveText("Change Logo", size = 24.sp, weight = FontWeight.ExtraBold)
                val sub = listOfNotNull(
                    channel.name,
                    if (picked) "Using your pick" else "Using its own logo",
                    query.takeIf { it.isNotBlank() }?.let { "\"$it\"" }
                ).joinToString("  ·  ")
                LiveText(sub, color = NuvioTheme.colors.TextSecondary, size = 13.sp, marquee = true)
            }
            // The logo it has now.
            Box(
                Modifier.clip(RoundedCornerShape(10.dp)).background(guideSurface()).padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) { ChannelLogo(channel.logo, backup = channel.logoBackup, size = 34.dp) }
        }
        Spacer(Modifier.height(14.dp))
        val buttons = listOf<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>>(
            Triple(Icons.Default.Search, "Search") { searchOpen = true },
            Triple(Icons.Default.PhoneAndroid, "From phone") { phoneOpen = true },
            Triple(Icons.Default.Refresh, "Its own") { viewModel.setChannelLogo(channel, null) },
            Triple(Icons.Default.Tune, "Sources") { sourcesOpen = true }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            buttons.forEachIndexed { i, (icon, label, action) ->
                EpgPanelButton(
                    icon = icon,
                    label = label,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (i == 0) Modifier.focusRequester(buttonsFocus) else Modifier)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                e.key == Key.DirectionLeft && i == 0 -> true
                                e.key == Key.DirectionRight && i == buttons.lastIndex -> true
                                e.key == Key.DirectionUp -> true
                                e.key == Key.DirectionDown -> { focusList(); true }
                                else -> false
                            }
                        },
                    onClick = action
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(NuvioTheme.colors.Border.copy(alpha = 0.5f)))
        Spacer(Modifier.height(8.dp))

        val list = choices.orEmpty()
        if (choices == null) {
            LiveText("Finding logos…", modifier = Modifier.padding(12.dp), color = NuvioTheme.colors.TextSecondary)
        } else if (list.isEmpty() && !libraryLoading) {
            LiveText(
                if (query.isBlank()) "No logos found for this channel. Try Search with another name." else "No logos match \"$query\".",
                modifier = Modifier.padding(12.dp), color = NuvioTheme.colors.TextSecondary, maxLines = 3
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onFocusChanged { listHasFocus = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        // Left: back to the guide's channels, to pick the next one (the panel follows).
                        Key.DirectionLeft -> { holdTop = false; onLeft(); true }
                        Key.DirectionRight -> true
                        Key.DirectionUp -> { moveInList(-1); true }
                        Key.DirectionDown -> { moveInList(1); true }
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            var lastGroup = -1
            list.forEachIndexed { index, choice ->
                if (choice.group != lastGroup) {
                    lastGroup = choice.group
                    val heading = when (choice.group) {
                        com.nuvio.tv.livetv.data.LogoChoice.PLAYLISTS -> "From your playlists"
                        com.nuvio.tv.livetv.data.LogoChoice.GUIDES -> "From your guides"
                        com.nuvio.tv.livetv.data.LogoChoice.TMDB -> "Show & movie logos (TMDB)"
                        else -> "Logo libraries"
                    }
                    item(key = "h$heading") {
                        LiveText(heading, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
                            color = NuvioTheme.colors.TextSecondary, size = 12.sp, weight = FontWeight.Bold)
                    }
                }
                item(key = "l" + choice.url) {
                    LogoChoiceRow(
                        choice = choice,
                        inUse = choice.url == channel.logo,
                        modifier = Modifier.focusRequester(rowRequester(index))
                            .onFocusChanged { if (it.isFocused) focusIndex = index },
                        onClick = { viewModel.setChannelLogo(channel, choice.url) }
                    )
                }
            }
            if (libraryLoading) item(key = "loading") {
                LiveText("Looking in the logo libraries and TMDB…", modifier = Modifier.padding(12.dp), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            }
        }
    }

    if (searchOpen) {
        TextInputDialog(
            title = "Search logos",
            initial = query.ifBlank { epgSearchSeed(channel.name) },
            hint = "Channel name",
            confirmLabel = "Search",
            onDismiss = { searchOpen = false },
            onConfirm = { q -> query = q.trim(); searchOpen = false }
        )
    }
    if (sourcesOpen) {
        LogoSourcesDialog(
            off = logoSourcesOff.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            onToggle = { key ->
                viewModel.updateSettings { s ->
                    val now = s.logoSourcesOff.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    s.copy(logoSourcesOff = (if (key in now) now - key else now + key).sorted().joinToString(","))
                }
            },
            onDismiss = { sourcesOpen = false }
        )
    }
    if (phoneOpen) {
        LogoFromPhoneDialog(
            channelName = channel.name,
            onDismiss = { phoneOpen = false },
            onUrl = { url -> viewModel.setChannelLogo(channel, url); phoneOpen = false }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** Where Change Logo looks: each source on or off (saved, and synced like other settings). */
@Composable
private fun LogoSourcesDialog(off: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    val sources = listOf(
        "tv-logos" to "tv-logos library",
        "iptv-org" to "iptv-org library",
        "tmdb" to "Show & movie logos (TMDB)",
        "playlists" to "Your playlists",
        "guides" to "Your guides"
    )
    val first = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss, width = 520.dp) {
        LiveText("Logo Sources", size = 20.sp, weight = FontWeight.Bold)
        LiveText("Where Change Logo looks. Turn off the ones you don't want in the list.", color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        sources.forEachIndexed { i, (key, label) ->
            val on = key !in off
            LiveFocusRow(
                modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                onClick = { onToggle(key) }
            ) { f ->
                LiveText(label, color = focusedTextColor(f), size = 16.sp, modifier = Modifier.weight(1f))
                LiveText(if (on) "On" else "Off", color = if (on) NuvioTheme.colors.Secondary else focusedSecondaryTextColor(f), size = 15.sp, weight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(6.dp))
        MenuItem("Done", onClick = onDismiss)
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

@Composable
private fun LogoChoiceRow(choice: com.nuvio.tv.livetv.data.LogoChoice, inUse: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = epgTileColors(focused, inUse)
    val shape = RoundedCornerShape(liveCorner())
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.background)
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> colors.border
                    inUse -> NuvioTheme.colors.Secondary.copy(alpha = 0.8f)
                    else -> Color.Transparent
                },
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The logo as the guide shows it: on the guide's own dark background (loads as you scroll).
        Box(
            Modifier.width(112.dp).height(60.dp).clip(RoundedCornerShape(8.dp)).background(guideSurface()),
            contentAlignment = Alignment.Center
        ) { ChannelLogo(choice.url, 40.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LiveText(choice.name, color = colors.text, size = 15.sp, weight = FontWeight.SemiBold, marquee = focused)
            LiveText(choice.from, color = focusedSecondaryTextColor(focused), size = 12.sp)
        }
        if (inUse) {
            Spacer(Modifier.width(8.dp))
            LiveTag("IN USE", NuvioTheme.colors.Secondary, NuvioTheme.colors.OnSecondary)
        }
    }
}

/** A logo's address typed on a phone: a QR code opens a small page on the home network. */
@Composable
private fun LogoFromPhoneDialog(channelName: String, onDismiss: () -> Unit, onUrl: (String) -> Unit) {
    var received by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var handle by remember { mutableStateOf<com.nuvio.tv.livetv.crash.PhoneInputServer.Handle?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val h = com.nuvio.tv.livetv.crash.PhoneInputServer.start(
            title = "Logo for $channelName",
            prompt = "Paste the web address of the logo (a picture link ending in .png, .jpg, .svg…), then tap Send to TV.",
            placeholder = "https://…/logo.png"
        ) { v -> received = v }
        handle = h
        noNetwork = h == null
        onDispose { h?.stop() }
    }
    LaunchedEffect(received) {
        val v = received ?: return@LaunchedEffect
        if (v.startsWith("http://", true) || v.startsWith("https://", true)) onUrl(v)
        else problem = "That isn't a web address (it should start with http:// or https://). Try again from your phone."
    }
    val qr = remember(handle?.url) {
        handle?.url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 360) }.getOrNull() }
    }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText("Logo from your phone", size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (noNetwork) {
            LiveText("Connect this TV to Wi-Fi to send a logo from your phone.", color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 3)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                qr?.let {
                    androidx.compose.foundation.Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(170.dp).background(Color.White).padding(6.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    LiveText(
                        "1. Put your phone on the same Wi-Fi as this TV.\n2. Scan the code with your phone's camera.\n3. Paste the logo's web address and tap Send to TV.",
                        color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 6
                    )
                    handle?.url?.let { LiveText(it.removePrefix("http://"), size = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                    problem?.let { LiveText(it, color = LIVE_RED, size = 13.sp, maxLines = 3, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        MenuItem("Close", onClick = onDismiss)
    }
}

/**
 * A part of the guide screen in a function of its own. The guide screen's body was one block of
 * code too big for Android to compile (over its size limit, so it always ran in the slow,
 * interpreted way), and all of it ran again at every key press. In parts, each part is compiled
 * and can run again on its own. [ColumnPart] and [RowPart] are the same inside a Column and a Row
 * (their content can still use weight and alignment).
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.BoxPart(
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) = content()

/** [BoxPart] inside a Column. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ColumnPart(
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) = content()

/** [BoxPart] inside a Row. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.RowPart(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) = content()

/** Hide all / show all while managing visibility: asked first. */
private enum class BulkVisibility { HIDE_GROUPS, SHOW_GROUPS, HIDE_CHANNELS, SHOW_CHANNELS }
