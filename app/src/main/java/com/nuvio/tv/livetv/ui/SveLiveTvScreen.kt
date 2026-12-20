package com.nuvio.tv.livetv.ui

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.parse.EpgProgramme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** TiviMate-like palette: near-black panels, one accent for focus. */
internal object SveColors {
    val Background = Color(0xFF0B0D12)
    val Panel = Color(0xFF12151C)
    val PanelAlt = Color(0xFF181C25)
    val Focus = Color(0xFF2B6BFF)
    val FocusSoft = Color(0x332B6BFF)
    val Selected = Color(0xFF222838)
    val Text = Color(0xFFF2F4F8)
    val TextDim = Color(0xFF9AA3B2)
    val TextFaint = Color(0xFF5F6878)
    val Progress = Color(0xFF2B6BFF)
    val ProgressTrack = Color(0xFF2A2F3B)
    val Live = Color(0xFFE53935)
    val Star = Color(0xFFFFC107)
}

private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
internal fun hhmm(ms: Long): String = clock.format(Date(ms))

private const val GROUP_WIDTH_DP = 230

private enum class SvePanel { NONE, GROUPS, SEARCH }
private const val HEADER_DP = 56

/**
 * Nuvio SVE Live TV, laid out like TiviMate: groups on the left, the group's channels with
 * now/next and progress in the middle, the preview window and programme info on the right. OK on
 * a channel plays it full screen (the preview grows into it); in full screen Up/Down zap, OK or
 * Left opens the channel list over the video, Back returns. The guide grid is one press away.
 */
@OptIn(UnstableApi::class)
@Composable
fun SveLiveTvScreen(
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    viewModel: SveLiveTvViewModel = hiltViewModel()
) {
    val ui by viewModel.ui.collectAsState()
    val fullscreen by viewModel.fullscreen.collectAsState()
    val tune by viewModel.tuneState.collectAsState()
    val focusedKey by viewModel.focusedKey.collectAsState()
    var guideMode by remember { mutableStateOf(false) }
    var optionsFor by remember { mutableStateOf<LiveRow?>(null) }
    var panel by remember { mutableStateOf(SvePanel.NONE) }
    var groupOptionsFor by remember { mutableStateOf<SveGroup?>(null) }
    val allGroups by viewModel.allGroups.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchRows by viewModel.searchRows.collectAsState()
    // The channel list takes focus when this changes (open, back from full screen/guide/options) and
    // never on a group change, so moving through the groups keeps focus there (TiviMate).
    var focusTick by remember { mutableIntStateOf(1) }
    var handledTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(fullscreen, guideMode, optionsFor == null, panel, groupOptionsFor == null) {
        if (!fullscreen && !guideMode && optionsFor == null && panel == SvePanel.NONE && groupOptionsFor == null) focusTick++
    }

    // Stop the stream when the app or screen goes to the background, resume on return.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onScreenHidden()
                Lifecycle.Event.ON_START -> viewModel.onScreenShown()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.onScreenHidden()
        }
    }

    BackHandler(enabled = !fullscreen && optionsFor == null && panel == SvePanel.NONE && groupOptionsFor == null) {
        if (guideMode) guideMode = false else onBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(SveColors.Background)
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val listW = (screenW - GROUP_WIDTH_DP.dp) * 0.5f
        val previewX = GROUP_WIDTH_DP.dp + listW + 20.dp
        val previewW = screenW - previewX - 28.dp
        val previewH = previewW * 9f / 16f
        val previewY = HEADER_DP.dp + 8.dp

        if (!guideMode) {
            ListLayout(
                ui = ui,
                focusedKey = focusedKey,
                tune = tune,
                listWidth = listW,
                previewTop = previewY + previewH,
                previewX = previewX,
                previewW = previewW,
                fullscreen = fullscreen,
                focusTick = focusTick,
                handledTick = handledTick,
                onFocusHandled = { handledTick = it },
                onGroup = viewModel::selectGroup,
                onFocusRow = { viewModel.onRowFocused(it.channel) },
                onPlay = { viewModel.play(it.channel) },
                onOptions = { optionsFor = it },
                onOpenGuide = { guideMode = true },
                onOpenSearch = { panel = SvePanel.SEARCH },
                onOpenGroups = { panel = SvePanel.GROUPS },
                onGroupOptions = { id -> groupOptionsFor = allGroups.firstOrNull { it.id == id } },
                onOpenSources = onOpenSources,
                onRefresh = viewModel::refreshAll
            )
        } else {
            SveTvGuide(
                ui = ui,
                focusedKey = focusedKey,
                programmes = viewModel::programmes,
                onPlay = { viewModel.play(it); guideMode = false },
                onClose = { guideMode = false }
            )
        }

        // The one video surface: the list's preview window, the guide's, or the whole screen.
        val showVideo = fullscreen || ui.hasSources
        if (showVideo) {
            val guideSlot = guidePreviewSlot(screenW)
            val x = when { fullscreen -> 0.dp; guideMode -> guideSlot.x; else -> previewX }
            val y = when { fullscreen -> 0.dp; guideMode -> guideSlot.y; else -> previewY }
            val w = when { fullscreen -> screenW; guideMode -> guideSlot.width; else -> previewW }
            val h = when { fullscreen -> screenH; guideMode -> guideSlot.height; else -> previewH }
            Box(
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(w, h)
                    .clip(RoundedCornerShape(if (fullscreen) 0.dp else 10.dp))
                    .background(Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setKeepContentOnPlayerReset(true)
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            player = viewModel.playback.player
                            // SVE: keep the screen awake (no Shield/Android TV screensaver) while a channel plays.
                            keepScreenOn = viewModel.playback.player.isPlaying
                            val awake = object : androidx.media3.common.Player.Listener {
                                override fun onIsPlayingChanged(isPlaying: Boolean) {
                                    keepScreenOn = isPlaying
                                }
                            }
                            viewModel.playback.player.addListener(awake)
                            tag = awake
                        }
                    },
                    onRelease = { view ->
                        (view.tag as? androidx.media3.common.Player.Listener)?.let { viewModel.playback.player.removeListener(it) }
                        view.keepScreenOn = false
                    },
                    update = { view -> if (view.player == null) view.player = viewModel.playback.player }
                )
                TuneOverlay(tune = tune, compact = !fullscreen)
            }
        }

        if (fullscreen) {
            SveFullscreenOverlay(
                ui = ui,
                tune = tune,
                onZap = viewModel::zap,
                onPlay = { viewModel.play(it.channel) },
                onLastChannel = viewModel::lastChannel,
                onRetry = viewModel::retry,
                onNextStream = viewModel::nextStream,
                onToggleFavorite = viewModel::toggleFavorite,
                onExit = viewModel::exitFullscreen
            )
        }

        when (panel) {
            SvePanel.GROUPS -> SveGroupsPanel(
                groups = allGroups,
                onToggle = { viewModel.setGroupHidden(it, !it.hidden) },
                onSetAll = viewModel::setAllGroupsHidden,
                onDismiss = { panel = SvePanel.NONE }
            )
            SvePanel.SEARCH -> SveSearchPanel(
                query = searchQuery,
                results = searchRows,
                nowMs = ui.nowMs,
                onQuery = viewModel::setSearchQuery,
                onPlay = { row -> panel = SvePanel.NONE; viewModel.play(row.channel) },
                onDismiss = { panel = SvePanel.NONE }
            )
            SvePanel.NONE -> Unit
        }

        groupOptionsFor?.let { group ->
            SveGroupOptionsPanel(
                group = group,
                onTogglePinned = { viewModel.setGroupPinned(group, !group.pinned); groupOptionsFor = null },
                onAllToFavorites = { viewModel.addGroupToFavorites(group); groupOptionsFor = null },
                onHide = { viewModel.setGroupHidden(group, true); groupOptionsFor = null },
                onDismiss = { groupOptionsFor = null }
            )
        }

        optionsFor?.let { row ->
            SveOptionsPanel(
                row = row,
                onDismiss = { optionsFor = null },
                onToggleFavorite = { viewModel.toggleFavorite(row.channel.key); optionsFor = null },
                onHide = { viewModel.hideChannel(row.channel.key); optionsFor = null },
                onNextStream = { viewModel.nextStream(); optionsFor = null },
                onGuide = { guideMode = true; optionsFor = null }
            )
        }
    }
}

@Composable
private fun ListLayout(
    ui: SveLiveUi,
    focusedKey: String?,
    tune: SveTuneState,
    listWidth: Dp,
    previewTop: Dp,
    previewX: Dp,
    previewW: Dp,
    fullscreen: Boolean,
    focusTick: Int,
    handledTick: Int,
    onFocusHandled: (Int) -> Unit,
    onGroup: (String) -> Unit,
    onFocusRow: (LiveRow) -> Unit,
    onPlay: (LiveRow) -> Unit,
    onOptions: (LiveRow) -> Unit,
    onOpenGuide: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGroups: () -> Unit,
    onGroupOptions: (String) -> Unit,
    onOpenSources: () -> Unit,
    onRefresh: () -> Unit
) {
    val listFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        Header(
            nowMs = ui.nowMs,
            onOpenGuide = onOpenGuide,
            onOpenSearch = onOpenSearch,
            onOpenGroups = onOpenGroups,
            onOpenSources = onOpenSources,
            onRefresh = onRefresh
        )
        Row(Modifier.fillMaxSize()) {
            GroupColumn(
                groups = ui.groups,
                selected = ui.selectedGroup,
                onGroup = onGroup,
                onGroupOptions = onGroupOptions,
                modifier = Modifier
                    .width(GROUP_WIDTH_DP.dp)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .width(listWidth)
                    .fillMaxHeight()
                    .background(SveColors.Panel)
            ) {
                when {
                    ui.loading -> CenterNote("Zenders laden…")
                    !ui.hasSources -> EmptySources(onOpenSources)
                    ui.rows.isEmpty() -> CenterNote(
                        if (ui.selectedGroup == SveLiveTvViewModel.GROUP_FAVORITES) {
                            "Nog geen favorieten. Houd OK ingedrukt op een zender of druk op Menu."
                        } else {
                            "Geen zenders in deze groep"
                        }
                    )
                    else -> ChannelList(
                        ui = ui,
                        focusedKey = focusedKey,
                        playingKey = tune.channel?.key,
                        focusRequester = listFocus,
                        takeFocus = !fullscreen,
                        focusTick = focusTick,
                        handledTick = handledTick,
                        onFocusHandled = onFocusHandled,
                        onFocusRow = onFocusRow,
                        onPlay = onPlay,
                        onOptions = onOptions
                    )
                }
            }
        }
    }
    // Programme info under the preview.
    val focusedRow = ui.rows.rowOf(focusedKey)
    if (focusedRow != null && ui.hasSources) {
        Column(
            modifier = Modifier
                .offset(x = previewX, y = previewTop + 16.dp)
                .width(previewW)
        ) {
            ProgrammeInfo(row = focusedRow, nowMs = ui.nowMs)
        }
    }
}

@Composable
private fun Header(
    nowMs: Long,
    onOpenGuide: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSources: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HEADER_DP.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Live TV", color = SveColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(24.dp))
        HeaderButton("TV-gids", onOpenGuide)
        HeaderButton("Zoeken", onOpenSearch)
        HeaderButton("Groepen", onOpenGroups)
        HeaderButton("Bronnen", onOpenSources)
        HeaderButton("Vernieuwen", onRefresh)
        Spacer(Modifier.weight(1f))
        Text(hhmm(nowMs), color = SveColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun HeaderButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .padding(end = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) SveColors.Focus else SveColors.PanelAlt)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(label, color = SveColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GroupColumn(
    groups: List<SveGroup>,
    selected: String,
    onGroup: (String) -> Unit,
    onGroupOptions: (String) -> Unit,
    modifier: Modifier
) {
    val state = rememberLazyListState()
    LazyColumn(
        state = state,
        modifier = modifier.padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(groups, key = { _, g -> g.id }) { _, group ->
            var focused by remember { mutableStateOf(false) }
            var groupLongPressed by remember { mutableStateOf(false) }
            val isSelected = group.id == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            focused -> SveColors.Focus
                            isSelected -> SveColors.Selected
                            else -> Color.Transparent
                        }
                    )
                    .onFocusChanged {
                        focused = it.isFocused
                        // TiviMate: a group opens as focus moves over it.
                        if (it.isFocused) onGroup(group.id)
                    }
                    .onPreviewKeyEvent { e ->
                        // Menu or long-press OK on a playlist group: its options (favorite, hide).
                        val isGroup = group.id.startsWith(SveLiveTvViewModel.GROUP_PREFIX)
                        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter
                        when {
                            !isGroup -> false
                            e.type == KeyEventType.KeyUp && e.key == Key.Menu -> { onGroupOptions(group.id); true }
                            ok && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0 -> {
                                if (!groupLongPressed) {
                                    groupLongPressed = true
                                    onGroupOptions(group.id)
                                }
                                true
                            }
                            ok && e.type == KeyEventType.KeyUp && groupLongPressed -> { groupLongPressed = false; true }
                            else -> false
                        }
                    }
                    .clickable { onGroup(group.id) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (group.pinned) "★ ${group.label}" else group.label,
                    color = if (isSelected || focused) SveColors.Text else SveColors.TextDim,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(group.count.toString(), color = SveColors.TextFaint, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ChannelList(
    ui: SveLiveUi,
    focusedKey: String?,
    playingKey: String?,
    focusRequester: FocusRequester,
    takeFocus: Boolean,
    focusTick: Int,
    handledTick: Int,
    onFocusHandled: (Int) -> Unit,
    onFocusRow: (LiveRow) -> Unit,
    onPlay: (LiveRow) -> Unit,
    onOptions: (LiveRow) -> Unit
) {
    val state = rememberLazyListState()
    val rows = ui.rows
    val focusIndex = rows.indexOfKey(focusedKey).coerceAtLeast(0)

    // A group change scrolls to its top (or the focused channel when it is in it); focus stays put.
    LaunchedEffect(ui.selectedGroup) {
        if (rows.isEmpty()) return@LaunchedEffect
        state.scrollToItem((focusIndex - 3).coerceAtLeast(0))
    }
    // Take focus only when asked (open, return from full screen, guide or options).
    LaunchedEffect(focusTick) {
        if (rows.isEmpty() || !takeFocus || focusTick == handledTick) return@LaunchedEffect
        state.scrollToItem((focusIndex - 3).coerceAtLeast(0))
        delay(80)
        if (runCatching { focusRequester.requestFocus() }.isSuccess) onFocusHandled(focusTick)
    }

    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)
    ) {
        itemsIndexed(rows, key = { _, row -> row.channel.key }) { index, row ->
            ChannelRow(
                row = row,
                nowMs = ui.nowMs,
                playing = row.channel.key == playingKey,
                modifier = if (index == focusIndex) Modifier.focusRequester(focusRequester) else Modifier,
                onFocus = { onFocusRow(row) },
                onClick = { onPlay(row) },
                onOptions = { onOptions(row) }
            )
        }
    }
}

@Composable
private fun ChannelRow(
    row: LiveRow,
    nowMs: Long,
    playing: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onOptions: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var longPressed by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    focused -> SveColors.Focus
                    playing -> SveColors.Selected
                    else -> Color.Transparent
                }
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter
                when {
                    // Long-press OK: the options panel, and the release must not also play the channel.
                    ok && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0 -> {
                        if (!longPressed) {
                            longPressed = true
                            onOptions()
                        }
                        true
                    }
                    ok && e.type == KeyEventType.KeyUp && longPressed -> {
                        longPressed = false
                        true
                    }
                    e.key == Key.Menu && e.type == KeyEventType.KeyUp -> {
                        onOptions()
                        true
                    }
                    else -> false
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            row.number,
            color = if (focused) SveColors.Text else SveColors.TextDim,
            fontSize = 14.sp,
            modifier = Modifier.width(44.dp)
        )
        ChannelLogo(row.channel, Modifier.size(width = 64.dp, height = 40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.shownName,
                    color = SveColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (row.favorite) {
                    Text("  ★", color = SveColors.Star, fontSize = 13.sp)
                }
                if (row.live) {
                    Text("  LIVE", color = SveColors.Live, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            val now = row.now
            Text(
                when {
                    now != null -> now.title
                    row.guideLoading -> "Gids laden…"
                    else -> "Geen programma-informatie"
                },
                color = if (focused) SveColors.Text else SveColors.TextDim,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            row.progress?.let { p -> ProgressBar(p, Modifier.padding(top = 4.dp).fillMaxWidth(0.9f)) }
        }
    }
}

@Composable
internal fun ChannelLogo(channel: Channel, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SveColors.PanelAlt),
        contentAlignment = Alignment.Center
    ) {
        if (!channel.logo.isNullOrBlank()) {
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp)
            )
        } else {
            Text(
                LiveTvModel.monogram(channel.name),
                color = SveColors.TextDim,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun ProgressBar(progress: Float, modifier: Modifier) {
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(SveColors.ProgressTrack)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(SveColors.Progress)
        )
    }
}

@Composable
internal fun ProgrammeInfo(row: LiveRow, nowMs: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChannelLogo(row.channel, Modifier.size(width = 72.dp, height = 44.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                "${row.number}  ${row.shownName}",
                color = SveColors.Text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            row.category?.let { Text(it, color = SveColors.TextDim, fontSize = 13.sp) }
        }
    }
    Spacer(Modifier.height(14.dp))
    val now = row.now
    if (now != null) {
        Text(
            "${hhmm(now.startMs)} – ${hhmm(now.stopMs)}",
            color = SveColors.TextDim,
            fontSize = 13.sp
        )
        Text(
            now.title,
            color = SveColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        row.progress?.let {
            ProgressBar(it, Modifier.padding(vertical = 6.dp).fillMaxWidth())
            val left = ((now.stopMs - nowMs) / 60_000L).coerceAtLeast(0)
            Text("nog $left min", color = SveColors.TextFaint, fontSize = 12.sp)
        }
    } else {
        Text(
            if (row.guideLoading) "Gids laden…" else "Geen programma-informatie",
            color = SveColors.TextDim,
            fontSize = 15.sp
        )
    }
    row.next?.let { next ->
        Spacer(Modifier.height(12.dp))
        Text("Hierna  ${hhmm(next.startMs)}", color = SveColors.TextFaint, fontSize = 12.sp)
        Text(
            next.title,
            color = SveColors.TextDim,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TuneOverlay(tune: SveTuneState, compact: Boolean) {
    val text = when (tune) {
        is SveTuneState.Tuning -> "Afstemmen…"
        is SveTuneState.Failed -> tune.reason
        else -> null
    } ?: return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = SveColors.Text,
            fontSize = if (compact) 13.sp else 18.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x99000000))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = SveColors.TextDim, fontSize = 15.sp)
    }
}

@Composable
private fun EmptySources(onOpenSources: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focus.requestFocus() }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Nog geen zenders", color = SveColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Voeg je Xtream-login of een M3U-playlist toe om te beginnen.",
            color = SveColors.TextDim,
            fontSize = 15.sp
        )
        Spacer(Modifier.height(18.dp))
        HeaderButton("Bron toevoegen", onOpenSources, Modifier.focusRequester(focus))
    }
}

/** Menu / long-press OK on a channel. */
@Composable
private fun SveOptionsPanel(
    row: LiveRow,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHide: () -> Unit,
    onNextStream: () -> Unit,
    onGuide: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { first.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .focusable(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(360.dp)
                .background(SveColors.Panel)
                .padding(24.dp)
        ) {
            Text(row.shownName, color = SveColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Spacer(Modifier.height(20.dp))
            PanelButton(
                if (row.favorite) "Verwijderen uit favorieten" else "Toevoegen aan favorieten",
                onToggleFavorite,
                Modifier.focusRequester(first)
            )
            if (row.channel.streams.size > 1) PanelButton("Andere stream proberen", onNextStream)
            PanelButton("TV-gids openen", onGuide)
            PanelButton("Zender verbergen", onHide)
            PanelButton("Sluiten", onDismiss)
        }
    }
}

@Composable
internal fun PanelButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) SveColors.Focus else SveColors.PanelAlt)
            .border(1.dp, if (focused) SveColors.Focus else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(label, color = SveColors.Text, fontSize = 15.sp)
    }
}

/** A programme as one line of text, for banners. */
internal fun EpgProgramme.line(): String = "${hhmm(startMs)}  $title"
