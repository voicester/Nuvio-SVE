package com.nuvio.tv.livetv.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Nuvio SVE: Live TV choices kept on this device: the playlist groups the user hid (TiviMate's
 * "hide group"; a big Xtream line has hundreds). Hidden groups' channels leave the group list and
 * "Alle zenders"; favorites keep them.
 */
@Singleton
class SveLiveTvPrefs @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("sve_livetv", Context.MODE_PRIVATE)

    private val _hiddenGroups = MutableStateFlow(read())
    val hiddenGroups: StateFlow<Set<String>> = _hiddenGroups.asStateFlow()

    fun setHidden(group: String, hidden: Boolean) =
        write(if (hidden) _hiddenGroups.value + group else _hiddenGroups.value - group)

    fun setAllHidden(groups: Collection<String>, hidden: Boolean) =
        write(if (hidden) _hiddenGroups.value + groups else _hiddenGroups.value - groups.toSet())

    private val _pinnedGroups = MutableStateFlow(readPinned())

    /** Favorite groups, in the order they were pinned: listed right under Favorites and Recents. */
    val pinnedGroups: StateFlow<List<String>> = _pinnedGroups.asStateFlow()

    fun setPinned(group: String, pinned: Boolean) {
        val now = _pinnedGroups.value.filter { it != group } + if (pinned) listOf(group) else emptyList()
        _pinnedGroups.value = now
        prefs.edit().putString(KEY_PINNED, now.joinToString(SEP)).apply()
    }

    private fun readPinned(): List<String> =
        prefs.getString(KEY_PINNED, null)?.split(SEP)?.filter { it.isNotEmpty() }.orEmpty()

    private fun read(): Set<String> = prefs.getStringSet(KEY_HIDDEN, emptySet())?.toSet().orEmpty()

    private fun write(groups: Set<String>) {
        _hiddenGroups.value = groups
        prefs.edit().putStringSet(KEY_HIDDEN, HashSet(groups)).apply()
    }

    private companion object {
        const val KEY_HIDDEN = "hidden_groups"
        const val KEY_PINNED = "pinned_groups"
        const val SEP = "\u0001"
    }
}
