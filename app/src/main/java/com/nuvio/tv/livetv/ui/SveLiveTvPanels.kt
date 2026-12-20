package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** A full-height panel on the right, over a dimmed screen (TiviMate's side menus). */
@Composable
private fun SidePanel(width: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .focusable(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .width(width.dp)
                .background(SveColors.Panel)
                .padding(24.dp)
        ) { content() }
    }
}

@Composable
private fun PanelField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        textStyle = TextStyle(color = SveColors.Text, fontSize = 17.sp),
        cursorBrush = SolidColor(SveColors.Focus),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SveColors.PanelAlt)
                    .border(2.dp, if (focused) SveColors.Focus else Color.Transparent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(hint, color = SveColors.TextFaint, fontSize = 16.sp)
                inner()
            }
        }
    )
}

/**
 * Manage groups: every playlist group with a tick for shown/hidden, a filter field (type "NL" to
 * find the Dutch groups among hundreds) and Show all / Hide all for what the filter lists.
 */
@Composable
fun SveGroupsPanel(
    groups: List<SveGroup>,
    onToggle: (SveGroup) -> Unit,
    onSetAll: (List<SveGroup>, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { first.requestFocus() }
    }
    val shown = remember(groups, filter) {
        val f = filter.trim().lowercase()
        if (f.isEmpty()) groups else groups.filter { f in it.label.lowercase() }
    }
    SidePanel(width = 520, onDismiss = onDismiss) {
        Text("Groepen beheren", color = SveColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        val visible = groups.count { !it.hidden }
        Text("$visible van ${groups.size} groepen zichtbaar", color = SveColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        PanelField(filter, { filter = it }, "Filter, bijv. NL of SPORT", Modifier.focusRequester(first))
        Spacer(Modifier.height(10.dp))
        Row {
            HeaderButton(if (filter.isBlank()) "Alles tonen" else "Gevonden tonen", { onSetAll(shown, false) })
            HeaderButton(if (filter.isBlank()) "Alles verbergen" else "Gevonden verbergen", { onSetAll(shown, true) })
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(shown, key = { it.id }) { group ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (focused) SveColors.Focus else Color.Transparent)
                        .onFocusChanged { focused = it.isFocused }
                        .clickable { onToggle(group) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (!group.hidden) SveColors.Focus else SveColors.PanelAlt)
                            .border(1.dp, SveColors.TextFaint, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!group.hidden) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        group.label,
                        color = if (group.hidden) SveColors.TextFaint else SveColors.Text,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(group.count.toString(), color = SveColors.TextFaint, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Search channels by name over the whole lineup; OK plays. */
@Composable
fun SveSearchPanel(
    query: String,
    results: List<LiveRow>,
    nowMs: Long,
    onQuery: (String) -> Unit,
    onPlay: (LiveRow) -> Unit,
    onDismiss: () -> Unit
) {
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { field.requestFocus() }
    }
    SidePanel(width = 620, onDismiss = onDismiss) {
        Text("Zender zoeken", color = SveColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        PanelField(query, onQuery, "Naam van de zender, bijv. NPO 1", Modifier.focusRequester(field))
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                query.isBlank() -> "Typ een naam; woorden mogen in elke volgorde."
                results.isEmpty() -> "Niets gevonden"
                else -> "${results.size} zenders"
            },
            color = SveColors.TextFaint,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(results, key = { it.channel.key }) { row ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (focused) SveColors.Focus else Color.Transparent)
                        .onFocusChanged { focused = it.isFocused }
                        .clickable { onPlay(row) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(row.number, color = SveColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(48.dp))
                    ChannelLogo(row.channel, Modifier.size(width = 56.dp, height = 36.dp))
                    Spacer(Modifier.width(12.dp))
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
                            listOfNotNull(SveLiveTvViewModel.groupOf(row.channel), row.now?.title).joinToString("  ·  "),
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

/** Menu / long-press OK on a playlist group: make it a favorite group, add all its channels, hide it. */
@Composable
fun SveGroupOptionsPanel(
    group: SveGroup,
    onTogglePinned: () -> Unit,
    onAllToFavorites: () -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { first.requestFocus() }
    }
    SidePanel(width = 380, onDismiss = onDismiss) {
        Text(group.label, color = SveColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        Text("${group.count} zenders", color = SveColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        PanelButton(
            if (group.pinned) "Verwijderen uit favoriete groepen" else "Favoriete groep (bovenaan zetten)",
            onTogglePinned,
            Modifier.focusRequester(first)
        )
        PanelButton("Alle ${group.count} zenders naar Favorieten", onAllToFavorites)
        PanelButton("Groep verbergen", onHide)
        PanelButton("Sluiten", onDismiss)
    }
}
