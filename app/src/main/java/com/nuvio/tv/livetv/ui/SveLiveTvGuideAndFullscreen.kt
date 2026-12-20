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
