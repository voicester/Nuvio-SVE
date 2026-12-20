package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.parse.EpgProgramme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SLOT_MS = 30 * 60_000L
private const val VISIBLE_MS = 2 * 60 * 60_000L // 2 hours across, as TiviMate
private const val MAX_AHEAD_MS = 3L * 24 * 60 * 60_000L
private const val CHANNEL_COL_DP = 260
private const val ROW_DP = 58
private const val PAGE_ROWS = 8

private val dayFormat = SimpleDateFormat("EEE d MMM", Locale("nl", "NL"))

/** Where the guide's preview window sits (the screen places the shared video there). */
internal data class GuidePreviewSlot(val x: Dp, val y: Dp, val width: Dp, val height: Dp)

internal fun guidePreviewSlot(screenW: Dp): GuidePreviewSlot {
    val w = screenW * 0.30f
    return GuidePreviewSlot(x = screenW - w - 28.dp, y = 18.dp, width = w, height = w * 9f / 16f)
}

/** One cell of a guide row: a programme, or a gap with no guide data. */
private data class GuideCell(val startMs: Long, val stopMs: Long, val programme: EpgProgramme?)

/** A row's programmes as contiguous cells over [from, to): gaps become "no information" cells. */
private fun cellsOf(programmes: List<EpgProgramme>, from: Long, to: Long): List<GuideCell> {
    val out = ArrayList<GuideCell>()
    var cursor = from
    for (p in programmes.sortedBy { it.startMs }) {
        if (p.stopMs <= cursor || p.startMs >= to) continue
        if (p.startMs > cursor) out += GuideCell(cursor, p.startMs, null)
        val start = maxOf(p.startMs, cursor)
        out += GuideCell(start, p.stopMs, p)
        cursor = p.stopMs
    }
    if (cursor < to) out += GuideCell(cursor, to, null)
    return out
}

/**
 * The TV guide, laid out like TiviMate: the focused programme's details at the top (with the live
 * preview beside them), and below the grid of channels down and two hours across with a "now" line.
 * Focus is the guide's own state (a row and a moment in time), so it can never get lost:
 * Up/Down change channel keeping the time, Left/Right step programme by programme and scroll the
 * time with them (later today, the coming days), CH+/CH- page, OK plays the channel, Back closes.
 */
@Composable
fun SveTvGuide(
    ui: SveLiveUi,
    focusedKey: String?,
    programmes: (key: String, fromMs: Long, toMs: Long) -> List<EpgProgramme>,
    onPlay: (Channel) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val rows = ui.rows
    val nowMs = ui.nowMs
    val earliest = nowMs - nowMs % SLOT_MS - SLOT_MS
    var windowStart by remember { mutableLongStateOf(nowMs - nowMs % SLOT_MS) }
    var focusTime by remember { mutableLongStateOf(nowMs) }
    var rowIndex by remember { mutableIntStateOf(rows.indexOfKey(focusedKey).coerceAtLeast(0)) }
    val windowEnd = windowStart + VISIBLE_MS
    val listState = rememberLazyListState()
    val keys = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        listState.scrollToItem((rowIndex - 3).coerceAtLeast(0))
        delay(50)
        runCatching { keys.requestFocus() }
    }
    // Keep the focused row on screen.
    LaunchedEffect(rowIndex) {
        val info = listState.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (rowIndex < first + 1 || rowIndex > last - 1) {
            listState.animateScrollToItem((rowIndex - 3).coerceAtLeast(0))
        }
    }

    // The programme under focus (a wider window, so a long programme is found from either edge).
    val focusedRow = rows.getOrNull(rowIndex.coerceIn(0, (rows.size - 1).coerceAtLeast(0)))
    val focusedCells = focusedRow?.let {
        cellsOf(programmes(it.channel.key, windowStart - VISIBLE_MS, windowEnd + VISIBLE_MS), windowStart - VISIBLE_MS, windowEnd + VISIBLE_MS)
    }.orEmpty()
    val focusedCell = focusedCells.firstOrNull { focusTime >= it.startMs && focusTime < it.stopMs }

    fun moveTime(forward: Boolean) {
        val cell = focusedCell
        if (forward) {
            val next = cell?.stopMs ?: (focusTime + SLOT_MS)
            if (next > nowMs + MAX_AHEAD_MS) return
            focusTime = next
            if (focusTime >= windowEnd - SLOT_MS / 2) windowStart = (focusTime - focusTime % SLOT_MS) - SLOT_MS
        } else {
            val prev = (cell?.startMs ?: focusTime) - 1
            if (prev < earliest) return
            focusTime = maxOf(prev, earliest)
            if (focusTime < windowStart) windowStart = maxOf(focusTime - focusTime % SLOT_MS - (VISIBLE_MS - 2 * SLOT_MS), earliest)
        }
        // Inside the window, focus the middle of the programme's visible part.
        focusedCells.firstOrNull { focusTime >= it.startMs && focusTime < it.stopMs }?.let { c ->
            val visStart = maxOf(c.startMs, windowStart)
            val visStop = minOf(c.stopMs, windowStart + VISIBLE_MS)
            if (visStop > visStart && focusTime !in visStart until visStop) focusTime = (visStart + visStop) / 2
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SveColors.Background)
            .focusRequester(keys)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || rows.isEmpty()) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { rowIndex = (rowIndex - 1).coerceAtLeast(0); true }
                    Key.DirectionDown -> { rowIndex = (rowIndex + 1).coerceAtMost(rows.lastIndex); true }
                    Key.ChannelUp, Key.PageUp -> { rowIndex = (rowIndex - PAGE_ROWS).coerceAtLeast(0); true }
                    Key.ChannelDown, Key.PageDown -> { rowIndex = (rowIndex + PAGE_ROWS).coerceAtMost(rows.lastIndex); true }
                    Key.DirectionRight -> { moveTime(true); true }
                    Key.DirectionLeft -> { moveTime(false); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        focusedRow?.let { onPlay(it.channel) }
                        true
                    }
                    Key.MediaFastForward -> { windowStart += VISIBLE_MS; focusTime = windowStart + SLOT_MS; true }
                    Key.MediaRewind -> {
                        windowStart = maxOf(windowStart - VISIBLE_MS, earliest)
                        focusTime = windowStart + SLOT_MS
                        true
                    }
                    else -> false
                }
            }
            .focusable()
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val slot = guidePreviewSlot(maxWidth)
            GuideHeader(
                row = focusedRow,
                cell = focusedCell,
                nowMs = nowMs,
                groupLabel = ui.groups.firstOrNull { it.id == ui.selectedGroup }?.label.orEmpty(),
                modifier = Modifier
                    .padding(start = 32.dp, top = 22.dp, end = 32.dp + slot.width + 28.dp)
                    .height(slot.height + 18.dp)
            )
        }
        TimeRuler(windowStart = windowStart, nowMs = nowMs)
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Geen zenders in deze groep", color = SveColors.TextDim, fontSize = 15.sp)
            }
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gridW = maxWidth - CHANNEL_COL_DP.dp
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(rows, key = { _, r -> r.channel.key }) { index, row ->
                    val cells = remember(row.channel.key, windowStart, nowMs / 60_000L) {
                        cellsOf(programmes(row.channel.key, windowStart, windowEnd), windowStart, windowEnd)
                    }
                    GuideGridRow(
                        row = row,
                        cells = cells,
                        windowStart = windowStart,
                        nowMs = nowMs,
                        gridWidth = gridW,
                        focusedRow = index == rowIndex,
                        focusTime = focusTime,
                        guideLoading = row.guideLoading
                    )
                }
            }
            val nowFraction = (nowMs - windowStart).toFloat() / VISIBLE_MS
            if (nowFraction in 0f..1f) {
                Box(
                    Modifier
                        .offset(x = CHANNEL_COL_DP.dp + gridW * nowFraction - 1.dp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(SveColors.Live)
                )
            }
        }
    }
}

@Composable
private fun GuideHeader(row: LiveRow?, cell: GuideCell?, nowMs: Long, groupLabel: String, modifier: Modifier) {
    Column(modifier) {
        Text("TV-gids · $groupLabel", color = SveColors.TextFaint, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        if (row == null) return@Column
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(row.channel, Modifier.size(width = 64.dp, height = 40.dp))
            Spacer(Modifier.width(12.dp))
            Text("${row.number}  ${row.shownName}", color = SveColors.TextDim, fontSize = 15.sp, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        val p = cell?.programme
        if (p != null) {
            Text(
                p.title,
                color = SveColors.Text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            val day = if (sameDay(p.startMs, nowMs)) "Vandaag" else dayFormat.format(Date(p.startMs))
            val minutes = ((p.stopMs - p.startMs) / 60_000L).coerceAtLeast(0)
            val parts = listOfNotNull(
                "$day ${hhmm(p.startMs)} – ${hhmm(p.stopMs)}",
                "$minutes min",
                p.category
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.startMs <= nowMs && nowMs < p.stopMs) {
                    Text(
                        "NU",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(SveColors.Live)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(parts.joinToString("  ·  "), color = SveColors.TextDim, fontSize = 14.sp)
            }
            if (p.startMs <= nowMs && nowMs < p.stopMs) {
                val progress = (nowMs - p.startMs).toFloat() / (p.stopMs - p.startMs).coerceAtLeast(1)
                ProgressBar(progress, Modifier.padding(top = 10.dp).fillMaxWidth(0.5f))
            }
        } else {
            Text(
                if (row.guideLoading) "Gids laden…" else "Geen programma-informatie",
                color = SveColors.TextDim,
                fontSize = 20.sp
            )
        }
    }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val f = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    return f.format(Date(a)) == f.format(Date(b))
}

@Composable
private fun TimeRuler(windowStart: Long, nowMs: Long) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(SveColors.Panel)
    ) {
        val gridW = maxWidth - CHANNEL_COL_DP.dp
        val label = if (sameDay(windowStart, nowMs)) "Vandaag" else dayFormat.format(Date(windowStart))
        Text(
            label,
            color = SveColors.TextDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 20.dp)
        )
        val slots = (VISIBLE_MS / SLOT_MS).toInt()
        for (i in 0 until slots) {
            Text(
                hhmm(windowStart + i * SLOT_MS),
                color = SveColors.TextDim,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = CHANNEL_COL_DP.dp + gridW * (i.toFloat() / slots) + 6.dp)
            )
        }
    }
}

@Composable
private fun GuideGridRow(
    row: LiveRow,
    cells: List<GuideCell>,
    windowStart: Long,
    nowMs: Long,
    gridWidth: Dp,
    focusedRow: Boolean,
    focusTime: Long,
    guideLoading: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(ROW_DP.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .width(CHANNEL_COL_DP.dp)
                .fillMaxHeight()
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (focusedRow) SveColors.Selected else Color.Transparent)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(row.number, color = SveColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(40.dp))
            ChannelLogo(row.channel, Modifier.size(width = 54.dp, height = 34.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                row.shownName,
                color = SveColors.Text,
                fontSize = 14.sp,
                fontWeight = if (focusedRow) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.width(gridWidth).fillMaxHeight()) {
            for (cell in cells) {
                val start = maxOf(cell.startMs, windowStart)
                val stop = minOf(cell.stopMs, windowStart + VISIBLE_MS)
                if (stop <= start) continue
                val x = gridWidth * ((start - windowStart).toFloat() / VISIBLE_MS)
                val w = gridWidth * ((stop - start).toFloat() / VISIBLE_MS)
                val focused = focusedRow && focusTime >= cell.startMs && focusTime < cell.stopMs
                val airing = cell.programme != null && cell.startMs <= nowMs && nowMs < cell.stopMs
                val ended = cell.stopMs <= nowMs
                Box(
                    Modifier
                        .offset(x = x)
                        .width(w)
                        .fillMaxHeight()
                        .padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when {
                                focused -> SveColors.Focus
                                airing -> SveColors.Selected
                                else -> SveColors.Panel
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val title = cell.programme?.title
                        ?: if (guideLoading) "Gids laden…" else "Geen informatie"
                    Column {
                        Text(
                            title,
                            color = when {
                                focused -> Color.White
                                ended -> SveColors.TextFaint
                                cell.programme == null -> SveColors.TextFaint
                                else -> SveColors.Text
                            },
                            fontSize = 14.sp,
                            fontWeight = if (airing || focused) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (cell.programme != null && w > 90.dp) {
                            Text(
                                "${hhmm(cell.startMs)} – ${hhmm(cell.stopMs)}",
                                color = if (focused) Color.White.copy(alpha = 0.8f) else SveColors.TextFaint,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
