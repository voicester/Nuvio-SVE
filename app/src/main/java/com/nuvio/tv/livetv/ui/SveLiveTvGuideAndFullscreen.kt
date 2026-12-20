package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.parse.EpgProgramme
import kotlinx.coroutines.delay

private const val SLOT_MS = 30 * 60_000L
private const val GUIDE_SLOTS = 6 // 3 hours on screen
private const val GUIDE_CHANNEL_COL_DP = 240
private const val GUIDE_ROW_DP = 56

/**
 * The guide grid (TiviMate's EPG): the shown group's channels down, 2.5 hours across from the
 * current half hour. Left/Right walk programmes and page the window at its edges; OK plays the
 * channel full screen; Back closes the guide.
 */
@Composable
fun SveGuideGrid(
    ui: SveLiveUi,
    focusedKey: String?,
    programmes: (key: String, fromMs: Long, toMs: Long) -> List<EpgProgramme>,
    onPlay: (Channel) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val baseStart = ui.nowMs - ui.nowMs % SLOT_MS
    // SVE v1: a fixed 3-hour window from the current half hour (no paging, so focus never drops).
    val windowStart = baseStart
    val windowEnd = windowStart + GUIDE_SLOTS * SLOT_MS
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val startIndex = ui.rows.indexOfKey(focusedKey).coerceAtLeast(0)

    LaunchedEffect(Unit) {
        listState.scrollToItem((startIndex - 2).coerceAtLeast(0))
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SveColors.Background)
    ) {
        // Title + time ruler.
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TV-gids", color = SveColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(16.dp))
            val group = ui.groups.firstOrNull { it.id == ui.selectedGroup }?.label.orEmpty()
            Text(group, color = SveColors.TextDim, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            Text(hhmm(ui.nowMs), color = SveColors.Text, fontSize = 20.sp)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp)) {
            val gridW = maxWidth - GUIDE_CHANNEL_COL_DP.dp
            for (i in 0 until GUIDE_SLOTS) {
                Text(
                    hhmm(windowStart + i * SLOT_MS),
                    color = SveColors.TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.offset(x = GUIDE_CHANNEL_COL_DP.dp + gridW * (i.toFloat() / GUIDE_SLOTS) + 6.dp)
                )
            }
        }
        if (ui.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Geen zenders in deze groep", color = SveColors.TextDim, fontSize = 15.sp)
            }
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gridW = maxWidth - GUIDE_CHANNEL_COL_DP.dp
            val nowFraction = ((ui.nowMs - windowStart).toFloat() / (windowEnd - windowStart))
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(ui.rows, key = { _, r -> r.channel.key }) { index, row ->
                    GuideRow(
                        row = row,
                        programmes = remember(row.channel.key, windowStart, ui.nowMs / 60_000L) {
                            programmes(row.channel.key, windowStart, windowEnd)
                        },
                        windowStart = windowStart,
                        windowEnd = windowEnd,
                        nowMs = ui.nowMs,
                        firstFocus = if (index == startIndex) firstFocus else null,
                        onPlay = { onPlay(row.channel) }
                    )
                }
            }
            // The "now" line.
            if (nowFraction in 0f..1f) {
                Box(
                    Modifier
                        .offset(x = GUIDE_CHANNEL_COL_DP.dp + gridW * nowFraction)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(SveColors.Live.copy(alpha = 0.8f))
                )
            }
        }
    }
}

@Composable
private fun GuideRow(
    row: LiveRow,
    programmes: List<EpgProgramme>,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    firstFocus: FocusRequester?,
    onPlay: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(GUIDE_ROW_DP.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .width(GUIDE_CHANNEL_COL_DP.dp)
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(row.number, color = SveColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(38.dp))
            ChannelLogo(row.channel, Modifier.size(width = 52.dp, height = 34.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                row.shownName,
                color = SveColors.Text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val total = (windowEnd - windowStart).toFloat()
        Row(Modifier.weight(1f).fillMaxHeight()) {
            if (programmes.isEmpty()) {
                GuideCell(
                    title = if (row.guideLoading) "Gids laden…" else row.shownName,
                    subtitle = if (row.guideLoading) null else "Geen programma-informatie",
                    weight = 1f,
                    live = false,
                    modifier = firstFocus?.let { Modifier.focusRequester(it) } ?: Modifier,
                    onPlay = onPlay,
                    atStart = true,
                    atEnd = true
                )
            } else {
                var cursor = windowStart
                var focusGiven = false
                programmes.forEachIndexed { i, p ->
                    val start = maxOf(p.startMs, windowStart)
                    val stop = minOf(p.stopMs, windowEnd)
                    if (start > cursor) {
                        Spacer(Modifier.weight((start - cursor) / total))
                    }
                    if (stop > start) {
                        val isNow = p.startMs <= nowMs && nowMs < p.stopMs
                        val takeFocus = firstFocus != null && !focusGiven && (isNow || i == programmes.lastIndex)
                        if (takeFocus) focusGiven = true
                        GuideCell(
                            title = p.title,
                            subtitle = "${hhmm(p.startMs)} – ${hhmm(p.stopMs)}",
                            weight = (stop - start) / total,
                            live = isNow,
                            modifier = if (takeFocus) Modifier.focusRequester(firstFocus!!) else Modifier,
                            onPlay = onPlay,
                            atStart = p.startMs <= windowStart,
                            atEnd = p.stopMs >= windowEnd || i == programmes.lastIndex
                        )
                        cursor = stop
                    }
                }
                if (cursor < windowEnd) Spacer(Modifier.weight((windowEnd - cursor) / total))
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.GuideCell(
    title: String,
    subtitle: String?,
    weight: Float,
    live: Boolean,
    modifier: Modifier,
    onPlay: () -> Unit,
    atStart: Boolean,
    atEnd: Boolean
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .weight(weight.coerceAtLeast(0.001f))
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    focused -> SveColors.Focus
                    live -> SveColors.Selected
                    else -> SveColors.Panel
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Keep focus inside the grid at its edges.
                (e.key == Key.DirectionRight && atEnd) || (e.key == Key.DirectionLeft && atStart)
            }
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column {
            Text(
                title,
                color = SveColors.Text,
                fontSize = 14.sp,
                fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            subtitle?.let {
                Text(it, color = SveColors.TextDim, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

/**
 * Full screen over the video: the zap banner (number, logo, name, now/next) shown on each channel
 * change and on OK-less key presses, and TiviMate's channel list over the left side on OK/Left.
 */
@Composable
fun SveFullscreenOverlay(
    ui: SveLiveUi,
    tune: SveTuneState,
    onZap: (Int) -> Unit,
    onPlay: (LiveRow) -> Unit,
    onLastChannel: () -> Unit,
    onRetry: () -> Unit,
    onNextStream: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onExit: () -> Unit
) {
    var showList by remember { mutableStateOf(false) }
    var bannerTick by remember { mutableIntStateOf(0) }
    var showBanner by remember { mutableStateOf(true) }
    val keyCatcher = remember { FocusRequester() }
    val playingKey = tune.channel?.key
    val playingRow = ui.rows.rowOf(playingKey)

    LaunchedEffect(playingKey, bannerTick) {
        showBanner = true
        delay(4_500)
        showBanner = false
    }
    LaunchedEffect(showList) {
        if (!showList) {
            delay(50)
            runCatching { keyCatcher.requestFocus() }
        }
    }

    BackHandler {
        when {
            showList -> showList = false
            else -> onExit()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(keyCatcher)
            .onPreviewKeyEvent { e ->
                if (showList || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp, Key.ChannelUp -> { onZap(-1); true }
                    Key.DirectionDown, Key.ChannelDown -> { onZap(1); true }
                    Key.DirectionCenter, Key.Enter, Key.DirectionLeft -> {
                        if (tune is SveTuneState.Failed && e.key != Key.DirectionLeft) onRetry() else showList = true
                        true
                    }
                    Key.DirectionRight, Key.Info -> { bannerTick++; true }
                    Key.Menu -> { onNextStream(); bannerTick++; true }
                    Key.MediaPrevious, Key.LastChannel -> { onLastChannel(); true }
                    else -> false
                }
            }
            .focusable()
    ) {
        if (showBanner && !showList && playingRow != null) {
            ZapBanner(playingRow, ui.nowMs, Modifier.align(Alignment.BottomCenter))
        }
        if (showList) {
            FullscreenChannelList(
                ui = ui,
                playingKey = playingKey,
                onPlay = { row ->
                    onPlay(row)
                    showList = false
                },
                onToggleFavorite = onToggleFavorite
            )
        }
    }
}

@Composable
private fun ZapBanner(row: LiveRow, nowMs: Long, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
            .padding(horizontal = 48.dp, vertical = 32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.number, color = SveColors.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(20.dp))
            ChannelLogo(row.channel, Modifier.size(width = 110.dp, height = 66.dp))
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.shownName, color = SveColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (row.favorite) Text("  ★", color = SveColors.Star, fontSize = 18.sp)
                }
                val now = row.now
                if (now != null) {
                    Text(
                        "${hhmm(now.startMs)} – ${hhmm(now.stopMs)}   ${now.title}",
                        color = SveColors.Text,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    row.progress?.let { ProgressBar(it, Modifier.padding(vertical = 6.dp).fillMaxWidth(0.6f)) }
                } else {
                    Text("Geen programma-informatie", color = SveColors.TextDim, fontSize = 16.sp)
                }
                row.next?.let {
                    Text("Hierna: ${it.line()}", color = SveColors.TextDim, fontSize = 15.sp, maxLines = 1)
                }
            }
            Text(hhmm(nowMs), color = SveColors.Text, fontSize = 22.sp)
        }
    }
}

@Composable
private fun FullscreenChannelList(
    ui: SveLiveUi,
    playingKey: String?,
    onPlay: (LiveRow) -> Unit,
    onToggleFavorite: (String) -> Unit
) {
    val state = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val index = ui.rows.indexOfKey(playingKey).coerceAtLeast(0)
    LaunchedEffect(Unit) {
        state.scrollToItem((index - 4).coerceAtLeast(0))
        delay(60)
        runCatching { focus.requestFocus() }
    }
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(460.dp)
                .fillMaxHeight()
                .background(Color(0xEE0B0D12))
        ) {
            val group = ui.groups.firstOrNull { it.id == ui.selectedGroup }?.label.orEmpty()
            Text(
                group,
                color = SveColors.TextDim,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp)
            )
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(ui.rows, key = { _, r -> r.channel.key }) { i, row ->
                    var focused by remember { mutableStateOf(false) }
                    Row(
                        modifier = (if (i == index) Modifier.focusRequester(focus) else Modifier)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    focused -> SveColors.Focus
                                    row.channel.key == playingKey -> SveColors.Selected
                                    else -> Color.Transparent
                                }
                            )
                            .border(0.dp, Color.Transparent, RoundedCornerShape(8.dp))
                            .onFocusChanged { focused = it.isFocused }
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyUp && e.key == Key.Menu) {
                                    onToggleFavorite(row.channel.key); true
                                } else {
                                    false
                                }
                            }
                            .clickable { onPlay(row) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(row.number, color = SveColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                        ChannelLogo(row.channel, Modifier.size(width = 54.dp, height = 34.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                row.shownName,
                                color = SveColors.Text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                row.now?.title ?: "",
                                color = SveColors.TextDim,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (row.favorite) Text("★", color = SveColors.Star, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
