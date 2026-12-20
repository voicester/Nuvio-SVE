package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.source.LiveSource
import com.nuvio.tv.livetv.source.LiveSourceManager
import com.nuvio.tv.livetv.source.SourceKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** The add-source form in progress. */
enum class SveAddMode { NONE, XTREAM, URL }

data class SveSourcesUi(
    val busy: Boolean = false,
    val message: String? = null,
    val error: Boolean = false,
    val addMode: SveAddMode = SveAddMode.NONE
)

@HiltViewModel
class SveLiveTvSourcesViewModel @Inject constructor(
    private val manager: LiveSourceManager
) : ViewModel() {

    val sources: StateFlow<List<LiveSource>> = manager.sources

    private val _ui = MutableStateFlow(SveSourcesUi())
    val ui: StateFlow<SveSourcesUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch { manager.loadChannels() }
    }

    fun setMode(mode: SveAddMode) {
        _ui.value = _ui.value.copy(addMode = mode, message = null, error = false)
    }

    fun addXtream(server: String, username: String, password: String) = run("Inloggen bij de Xtream-server…") {
        when (val r = manager.checkXtream(server, username, password)) {
            is LiveSourceManager.CheckResult.Refused -> fail(r.reason)
            is LiveSourceManager.CheckResult.Ready -> added(manager.add(r.checked), r.checked.listed)
        }
    }

    /** An M3U playlist, an XMLTV guide, or a pasted Xtream `get.php` link (signs in as Xtream). */
    fun addUrl(url: String) = run("Link controleren…") {
        when (val r = manager.checkLink(url.trim())) {
            is LiveSourceManager.CheckResult.Refused -> fail(r.reason)
            is LiveSourceManager.CheckResult.Ready -> {
                val result = manager.add(r.checked)
                added(result, r.checked.listed)
                // A playlist that names its own guide (url-tvg): add that guide too, as TiviMate does.
                val guides = (result as? LiveSourceManager.AddResult.Added)?.source?.headerGuides?.urls.orEmpty()
                if (guides.isNotEmpty()) {
                    val records = manager.addHeaderGuides(guides.map { it to "Gids: " + hostOf(it) })
                    records?.forEach { manager.refresh(it.id) }
                }
            }
        }
    }

    fun refresh(id: String) = run("Vernieuwen…") {
        val after = manager.refresh(id)
        if (after?.lastError != null) fail(after.lastError) else done("Vernieuwd")
    }

    fun remove(id: String) = run("Verwijderen…") {
        if (manager.remove(id)) done("Verwijderd") else fail("Verwijderen mislukt")
    }

    private fun added(result: LiveSourceManager.AddResult, listed: Int) {
        when (result) {
            is LiveSourceManager.AddResult.Added -> {
                val what = if (result.source.kind == SourceKind.XMLTV) "gids met $listed zenders" else "$listed zenders"
                _ui.value = SveSourcesUi(message = "Toegevoegd: ${result.source.name} ($what)")
            }
            is LiveSourceManager.AddResult.Refused -> fail(result.reason)
        }
    }

    private fun done(message: String) {
        _ui.value = _ui.value.copy(busy = false, message = message, error = false)
    }

    private fun fail(reason: String) {
        _ui.value = _ui.value.copy(busy = false, message = reason, error = true)
    }

    private fun run(busyText: String, block: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, message = busyText, error = false)
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                fail(e.message ?: "Er ging iets mis")
            }
        }
    }

    private fun hostOf(url: String): String = runCatching { java.net.URI(url).host }.getOrNull() ?: url
}

/** Live TV sources: Xtream logins, M3U playlists and XMLTV guides. */
@Composable
fun SveLiveTvSourcesScreen(
    onBack: () -> Unit,
    viewModel: SveLiveTvSourcesViewModel = hiltViewModel()
) {
    val sources by viewModel.sources.collectAsState()
    val ui by viewModel.ui.collectAsState()
    BackHandler {
        if (ui.addMode != SveAddMode.NONE) viewModel.setMode(SveAddMode.NONE) else onBack()
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(ui.addMode) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(SveColors.Background)
            .padding(32.dp)
    ) {
        Column(Modifier.width(420.dp).fillMaxHeight()) {
            Text("Live TV-bronnen", color = SveColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Voeg je IPTV-abonnement toe. Een Xtream-login haalt zenders én TV-gids op.",
                color = SveColors.TextDim,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(20.dp))
            when (ui.addMode) {
                SveAddMode.NONE -> {
                    PanelButton("Xtream-login toevoegen", { viewModel.setMode(SveAddMode.XTREAM) }, Modifier.focusRequester(firstFocus))
                    PanelButton("M3U- of EPG-link toevoegen", { viewModel.setMode(SveAddMode.URL) })
                    PanelButton("Terug naar Live TV", onBack)
                }
                SveAddMode.XTREAM -> XtreamForm(
                    busy = ui.busy,
                    firstFocus = firstFocus,
                    onSubmit = viewModel::addXtream,
                    onCancel = { viewModel.setMode(SveAddMode.NONE) }
                )
                SveAddMode.URL -> UrlForm(
                    busy = ui.busy,
                    firstFocus = firstFocus,
                    onSubmit = viewModel::addUrl,
                    onCancel = { viewModel.setMode(SveAddMode.NONE) }
                )
            }
            ui.message?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, color = if (ui.error) SveColors.Live else SveColors.TextDim, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.width(32.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text("Toegevoegd", color = SveColors.TextDim, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            val shown = sources.filter { it.kind != SourceKind.STREMIO }
            if (shown.isEmpty()) {
                Text("Nog geen bronnen.", color = SveColors.TextFaint, fontSize = 15.sp)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { source ->
                    SourceCard(
                        source = source,
                        onRefresh = { viewModel.refresh(source.id) },
                        onRemove = { viewModel.remove(source.id) }
                    )
                }
            }
        }
    }
}

private val dateTime = SimpleDateFormat("d MMM HH:mm", Locale.getDefault())

@Composable
private fun SourceCard(source: LiveSource, onRefresh: () -> Unit, onRemove: () -> Unit) {
    var confirmRemove by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SveColors.Panel)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                kindLabel(source.kind),
                color = SveColors.Text,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(SveColors.Selected)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                source.name,
                color = SveColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        val count = if (source.kind == SourceKind.XMLTV) "${source.channelCount} zenders gekoppeld" else "${source.channelCount} zenders"
        val refreshed = source.lastRefreshMs?.let { " · bijgewerkt ${dateTime.format(Date(it))}" }.orEmpty()
        Text(count + refreshed, color = SveColors.TextDim, fontSize = 13.sp)
        source.account?.expiresAtMs?.let {
            Text("Abonnement loopt tot ${dateTime.format(Date(it))}", color = SveColors.TextDim, fontSize = 13.sp)
        }
        source.lastError?.let { Text(it, color = SveColors.Live, fontSize = 13.sp, maxLines = 2) }
        Spacer(Modifier.height(10.dp))
        Row {
            HeaderButton("Vernieuwen", onRefresh)
            if (confirmRemove) {
                HeaderButton("Zeker weten? Verwijderen", onRemove)
                HeaderButton("Annuleren", { confirmRemove = false })
            } else {
                HeaderButton("Verwijderen", { confirmRemove = true })
            }
        }
    }
}

private fun kindLabel(kind: SourceKind): String = when (kind) {
    SourceKind.XTREAM -> "XTREAM"
    SourceKind.M3U -> "M3U"
    SourceKind.XMLTV -> "EPG"
    SourceKind.PACK -> "PACK"
    SourceKind.STREMIO -> "ADDON"
}

@Composable
private fun XtreamForm(
    busy: Boolean,
    firstFocus: FocusRequester,
    onSubmit: (String, String, String) -> Unit,
    onCancel: () -> Unit
) {
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    SveTextField("Server (bijv. http://provider.tv:8080)", server, { server = it }, KeyboardType.Uri, Modifier.focusRequester(firstFocus))
    SveTextField("Gebruikersnaam", user, { user = it })
    SveTextField("Wachtwoord", pass, { pass = it }, KeyboardType.Password, password = true)
    Spacer(Modifier.height(8.dp))
    PanelButton(if (busy) "Bezig…" else "Inloggen en toevoegen", { if (!busy) onSubmit(server, user, pass) })
    PanelButton("Annuleren", onCancel)
}

@Composable
private fun UrlForm(
    busy: Boolean,
    firstFocus: FocusRequester,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var url by remember { mutableStateOf("") }
    SveTextField("Link naar M3U-playlist of XMLTV-gids", url, { url = it }, KeyboardType.Uri, Modifier.focusRequester(firstFocus))
    Text(
        "Een Xtream get.php-link wordt automatisch als Xtream-login toegevoegd.",
        color = SveColors.TextFaint,
        fontSize = 12.sp,
        modifier = Modifier.padding(vertical = 4.dp)
    )
    PanelButton(if (busy) "Bezig…" else "Toevoegen", { if (!busy) onSubmit(url) })
    PanelButton("Annuleren", onCancel)
}

@Composable
private fun SveTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier,
    password: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 5.dp)) {
        Text(label, color = SveColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Next),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = SveColors.Text, fontSize = 16.sp),
            cursorBrush = SolidColor(SveColors.Focus),
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SveColors.PanelAlt)
                        .border(2.dp, if (focused) SveColors.Focus else Color.Transparent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) { inner() }
            }
        )
    }
}
