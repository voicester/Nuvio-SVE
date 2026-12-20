package com.nuvio.tv.livetv.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.di.Download
import com.nuvio.tv.livetv.data.ChannelRepository
import com.nuvio.tv.livetv.data.GuideRepository
import com.nuvio.tv.livetv.data.GuideShift
import com.nuvio.tv.livetv.data.HiddenChannelStore
import com.nuvio.tv.livetv.data.LiveTvUserState
import com.nuvio.tv.livetv.data.LiveTvUserStore
import com.nuvio.tv.livetv.data.SveLiveTvPrefs
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.model.EpgRef
import com.nuvio.tv.livetv.parse.EpgProgramme
import com.nuvio.tv.livetv.parse.EpgSnapshot
import com.nuvio.tv.livetv.resolve.StreamResolver
import com.nuvio.tv.livetv.source.IptvMetadataRepository
import com.nuvio.tv.livetv.source.LiveSourceManager
import com.nuvio.tv.livetv.source.SourceKind
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

/** One entry of the group column (TiviMate's left list). [hidden]: only in the manage panel. */
data class SveGroup(val id: String, val label: String, val count: Int, val hidden: Boolean = false, val pinned: Boolean = false)

/** What the Live TV screen shows. */
data class SveLiveUi(
    val loading: Boolean = true,
    val hasSources: Boolean = true,
    val groups: List<SveGroup> = emptyList(),
    val selectedGroup: String = SveLiveTvViewModel.GROUP_ALL,
    val rows: List<LiveRow> = emptyList(),
    val nowMs: Long = System.currentTimeMillis(),
    val guideLoading: Boolean = false
)

/**
 * Nuvio SVE Live TV: the TiviMate-style screen's state. The data side (sources, channel cache,
 * guides, matching, favorites) is Nuvio KE's, ported unchanged; this view model only shapes it into
 * groups (the playlist's own groups, as TiviMate lists them), rows with now/next, and drives the
 * one player shared by the preview and full screen.
 */
@HiltViewModel
class SveLiveTvViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sourceManager: LiveSourceManager,
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val metadataRepository: IptvMetadataRepository,
    private val hiddenStore: HiddenChannelStore,
    private val userStore: LiveTvUserStore,
    private val resolver: StreamResolver,
    private val prefs: SveLiveTvPrefs,
    @Download client: OkHttpClient
) : ViewModel() {

    val playback = SveLivePlayback(
        context = context,
        client = client,
        scope = viewModelScope,
        streamsFor = { sourceManager.streamsFor(it) },
        resolve = { resolver.resolve(it, fresh = false).stream }
    )
    val tuneState: StateFlow<SveTuneState> = playback.state

    private val loaded = MutableStateFlow(false)
    private val guidesRead = MutableStateFlow(false)
    private val selectedGroup = MutableStateFlow(GROUP_ALL)

    private val _fullscreen = MutableStateFlow(false)
    val fullscreen: StateFlow<Boolean> = _fullscreen.asStateFlow()

    private val _focusedKey = MutableStateFlow<String?>(null)
    val focusedKey: StateFlow<String?> = _focusedKey.asStateFlow()

    private val _previousKey = MutableStateFlow<String?>(null)

    private var previewJob: Job? = null

    private val sourceFacts = sourceManager.sources
        .map { list -> list.map { it.id } to GuideShift.headerShifts(list.associate { it.id to it.playlistAttrs }) }
        .distinctUntilChanged()

    private val guideCountries = sourceManager.sources.map(LiveTvModel::guideCountries).distinctUntilChanged()

    private val hasChannelSource = sourceManager.sources
        .map { list -> list.any { it.kind != SourceKind.XMLTV } }
        .distinctUntilChanged()

    private val lineup: StateFlow<Lineup?> = combine(
        loaded,
        channelRepository.channels,
        sourceFacts,
        metadataRepository.metadata,
        hiddenStore.keys
    ) { isLoaded, all, (ids, shifts), meta, hidden ->
        if (isLoaded) LiveTvModel.lineup(all, ids, meta, hidden, shifts) else null
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val userState: StateFlow<LiveTvUserState?> = userStore.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Each listable channel's guide (EPG) channel; null until the guides are read and matched. */
    private val refs: StateFlow<Map<String, EpgRef>?> = combine(
        lineup.filterNotNull(),
        guideCountries,
        guideRepository.guides,
        channelRepository.overrides,
        guidesRead
    ) { l, countries, guides, overrides, read ->
        if (read) LiveTvModel.guideRefs(l.channels, countries, guides, overrides) else null
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val minute = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(MINUTE_MS - now % MINUTE_MS)
        }
    }

    private data class Inputs(
        val lineup: Lineup?,
        val user: LiveTvUserState?,
        val group: String,
        val refs: Map<String, EpgRef>?,
        val hasChannelSource: Boolean,
        val hidden: Set<String> = emptySet(),
        val pinned: List<String> = emptyList()
    )

    private val inputs = combine(
        combine(lineup, userState, selectedGroup, refs, hasChannelSource) { l, u, g, r, has -> Inputs(l, u, g, r, has) },
        prefs.hiddenGroups,
        prefs.pinnedGroups
    ) { input, hidden, pinned -> input.copy(hidden = hidden, pinned = pinned) }

    /** Every playlist group with its count and whether it is hidden: the manage-groups panel. */
    val allGroups: StateFlow<List<SveGroup>> = combine(lineup, prefs.hiddenGroups, prefs.pinnedGroups) { l, hidden, pinned ->
        if (l == null) {
            emptyList()
        } else {
            val counts = LinkedHashMap<String, Int>()
            for (ch in l.channels) {
                val g = groupOf(ch)
                counts[g] = (counts[g] ?: 0) + 1
            }
            counts.map { (name, count) ->
                SveGroup(GROUP_PREFIX + name, name, count, hidden = name in hidden, pinned = name in pinned)
            }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /** Channels whose name holds every word of the query (hidden groups included: search finds all). */
    val searchRows: StateFlow<List<LiveRow>> = combine(
        combine(lineup, _searchQuery, refs, ::Triple),
        guideRepository.guides,
        userState
    ) { (l, query, r), guides, user ->
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (l == null || words.isEmpty()) return@combine emptyList<LiveRow>()
        val hits = l.channels.asSequence()
            .filter { ch -> val n = ch.name.lowercase(); words.all { it in n } }
            .take(SEARCH_LIMIT)
            .toList()
        val favorites = user?.favorites.orEmpty().toSet()
        val found: List<LiveRow> = LiveTvModel.rows(hits, l.numbers, r.orEmpty(), guides, System.currentTimeMillis(), favorites, r == null)
        found
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setGroupHidden(group: SveGroup, hidden: Boolean) {
        if (group.id.startsWith(GROUP_PREFIX)) prefs.setHidden(group.label, hidden)
    }

    /** Pins [group] under Favorites/Recents (a favorite group), or unpins it. */
    fun setGroupPinned(group: SveGroup, pinned: Boolean) {
        if (group.id.startsWith(GROUP_PREFIX)) prefs.setPinned(group.label, pinned)
    }

    /** Adds every channel of [group] to the favorites (the store keeps at most 500). */
    fun addGroupToFavorites(group: SveGroup) {
        val l = lineup.value ?: return
        val name = group.id.removePrefix(GROUP_PREFIX)
        val keys = l.channels.filter { groupOf(it) == name }.map { it.key }
        viewModelScope.launch { userStore.addFavorites(keys) }
    }

    fun setAllGroupsHidden(groups: List<SveGroup>, hidden: Boolean) {
        prefs.setAllHidden(groups.filter { it.id.startsWith(GROUP_PREFIX) }.map { it.label }, hidden)
    }

    val ui: StateFlow<SveLiveUi> = combine(inputs, guideRepository.guides, minute) { input, guides, nowMs ->
        val l = input.lineup ?: return@combine SveLiveUi(loading = true, hasSources = input.hasChannelSource)
        val favorites = input.user?.favorites.orEmpty()
        val recents = input.user?.recentKeys.orEmpty()
        val lists = LiveTvModel.userLists(l, favorites, recents)
        val groups = buildGroups(l, lists, input.hidden, input.pinned)
        val group = input.group.takeIf { id -> groups.any { it.id == id } } ?: GROUP_ALL
        val channels = channelsOf(group, l, lists, input.hidden)
        val rows = LiveTvModel.rows(
            channels = channels,
            numbers = l.numbers,
            refs = input.refs.orEmpty(),
            guides = guides,
            nowMs = nowMs,
            favorites = lists.favoriteKeys,
            guideLoading = input.refs == null
        )
        SveLiveUi(
            loading = false,
            hasSources = input.hasChannelSource,
            groups = groups,
            selectedGroup = group,
            rows = rows,
            nowMs = nowMs,
            guideLoading = input.refs == null
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SveLiveUi())

    init {
        viewModelScope.launch {
            hiddenStore.load()
            sourceManager.loadChannels()
            loaded.value = true
            sourceManager.loadGuides()
            guidesRead.value = true
            sourceManager.refreshStale()
        }
        // Open on the last-watched channel, in the group it was last watched from.
        viewModelScope.launch {
            val user = userState.filterNotNull().first()
            user.lastFilter?.let { saved -> selectedGroup.value = saved }
            if (_focusedKey.value == null) _focusedKey.value = user.recentKeys.firstOrNull()
        }
        // A channel counts as watched after 10 s of playback (Recents).
        viewModelScope.launch {
            playback.state
                .map { (it as? SveTuneState.Playing)?.channel?.key }
                .distinctUntilChanged()
                .collect { key ->
                    if (key == null) return@collect
                    launch {
                        delay(RECENT_AFTER_MS)
                        if ((playback.state.value as? SveTuneState.Playing)?.channel?.key == key) {
                            userStore.recordWatched(key, System.currentTimeMillis())
                        }
                    }
                }
        }
    }

    fun selectGroup(id: String) {
        if (selectedGroup.value == id) return
        selectedGroup.value = id
        viewModelScope.launch { userStore.setLastFilter(id) }
    }

    /** A row got focus: remember it, and preview it once focus rests there. */
    fun onRowFocused(channel: Channel) {
        _focusedKey.value = channel.key
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(PREVIEW_DELAY_MS)
            tune(channel)
        }
    }

    /** OK on a row: play it full screen (a second OK on the playing channel also goes full screen). */
    fun play(channel: Channel) {
        previewJob?.cancel()
        _focusedKey.value = channel.key
        tune(channel)
        _fullscreen.value = true
    }

    fun exitFullscreen() {
        _fullscreen.value = false
    }

    /** Channel up/down in full screen, within the shown group. */
    fun zap(step: Int) {
        val rows = ui.value.rows
        if (rows.isEmpty()) return
        val from = playback.state.value.channel?.key ?: _focusedKey.value
        val index = rows.indexOfKey(from)
        val target = if (index < 0) rows.first() else rows[Math.floorMod(index + step, rows.size)]
        _focusedKey.value = target.channel.key
        tune(target.channel)
    }

    /** Back to the channel watched before this one. */
    fun lastChannel() {
        val key = _previousKey.value ?: return
        val channel = lineup.value?.channel(key) ?: return
        _focusedKey.value = key
        tune(channel)
    }

    fun toggleFavorite(key: String) {
        viewModelScope.launch { userStore.toggleFavorite(key) }
    }

    fun hideChannel(key: String) {
        viewModelScope.launch { hiddenStore.setHidden(key, true) }
    }

    fun retry() = playback.retry()

    fun nextStream() = playback.nextStream()

    /** Refreshes every source now (playlists, Xtream logins, guides). */
    fun refreshAll() {
        viewModelScope.launch {
            for (source in sourceManager.sources.value) sourceManager.refresh(source.id)
        }
    }

    /** The screen went to the background: stop the stream (the player stays for a quick return). */
    fun onScreenHidden() {
        previewJob?.cancel()
        playback.stop()
    }

    fun onScreenShown() {
        val key = _focusedKey.value ?: return
        val channel = lineup.value?.channel(key) ?: return
        if (playback.state.value is SveTuneState.Idle) tune(channel)
    }

    /**
     * [key]'s programmes overlapping [fromMs, toMs), in wall-clock time (the channel's guide shift
     * applied). Empty when the channel has no guide.
     */
    fun programmes(key: String, fromMs: Long, toMs: Long): List<EpgProgramme> {
        val l = lineup.value ?: return emptyList()
        val ch = l.channel(key) ?: return emptyList()
        val ref = refs.value?.get(key) ?: return emptyList()
        val snapshot: EpgSnapshot = guideRepository.guides.value[ref.epgSourceId] ?: return emptyList()
        val shift = GuideShift.forGuide(ch, snapshot, ref.epgChannelId)
        return snapshot.programmes[ref.epgChannelId].orEmpty()
            .asSequence()
            .map { if (shift == 0L) it else it.copy(startMs = it.startMs + shift, stopMs = it.stopMs + shift) }
            .filter { it.stopMs > fromMs && it.startMs < toMs }
            .toList()
    }

    private fun tune(channel: Channel) {
        val current = playback.state.value.channel?.key
        if (current != null && current != channel.key) _previousKey.value = current
        playback.tune(channel)
    }

    private fun buildGroups(l: Lineup, lists: UserLists, hidden: Set<String>, pinned: List<String>): List<SveGroup> {
        val counts = LinkedHashMap<String, Int>()
        var visible = 0
        for (ch in l.channels) {
            val g = groupOf(ch)
            if (g in hidden) continue
            counts[g] = (counts[g] ?: 0) + 1
            visible++
        }
        return buildList {
            add(SveGroup(GROUP_FAVORITES, "Favorieten", lists.favorites.size))
            add(SveGroup(GROUP_RECENTS, "Recent bekeken", lists.recents.size))
            // Favorite groups first, in the order they were pinned (TiviMate's favorite groups).
            for (name in pinned) counts[name]?.let { add(SveGroup(GROUP_PREFIX + name, name, it, pinned = true)) }
            add(SveGroup(GROUP_ALL, "Alle zenders", visible))
            counts.forEach { (name, count) ->
                if (name !in pinned) add(SveGroup(GROUP_PREFIX + name, name, count))
            }
        }
    }

    private fun channelsOf(group: String, l: Lineup, lists: UserLists, hidden: Set<String>): List<Channel> = when {
        group == GROUP_FAVORITES -> lists.favorites
        group == GROUP_RECENTS -> lists.recents
        group.startsWith(GROUP_PREFIX) -> {
            val name = group.removePrefix(GROUP_PREFIX)
            l.channels.filter { groupOf(it) == name }
        }
        hidden.isEmpty() -> l.channels
        else -> l.channels.filter { groupOf(it) !in hidden }
    }

    override fun onCleared() {
        playback.release()
        super.onCleared()
    }

    companion object {
        const val GROUP_FAVORITES = "sve:favorites"
        const val GROUP_RECENTS = "sve:recents"
        const val GROUP_ALL = "sve:all"
        const val GROUP_PREFIX = "sve:group:"
        private const val NO_GROUP = "Overig"
        private const val MINUTE_MS = 60_000L
        private const val PREVIEW_DELAY_MS = 700L
        private const val RECENT_AFTER_MS = 10_000L
        private const val SEARCH_LIMIT = 300

        /** TiviMate lists a playlist by its own groups (an Xtream login's categories). */
        fun groupOf(ch: Channel): String = ch.groups.firstOrNull()?.trim()?.ifEmpty { null } ?: NO_GROUP
    }
}
