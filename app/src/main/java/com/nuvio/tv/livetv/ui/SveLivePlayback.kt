package com.nuvio.tv.livetv.ui

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.model.LiveStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** Where the Live TV player is. */
sealed interface SveTuneState {
    val channel: Channel?

    data object Idle : SveTuneState {
        override val channel: Channel? = null
    }

    data class Tuning(override val channel: Channel) : SveTuneState
    data class Playing(override val channel: Channel) : SveTuneState
    data class Failed(override val channel: Channel, val reason: String) : SveTuneState
}

/**
 * Nuvio SVE: the one Live TV player, shared by the preview window and full screen (as TiviMate does:
 * the preview just grows). Plays a channel's streams in source order and falls through to the next
 * stream on an error. Plain Media3 on the official NuvioTV engine AARs; none of KE's player stack.
 *
 * [streamsFor] gives a channel's streams (its own list, or the source's play-time lookup) and
 * [resolve] turns a stream into a playable one (free broadcaster resolvers); both may throw.
 */
@OptIn(UnstableApi::class)
class SveLivePlayback(
    context: Context,
    client: OkHttpClient,
    private val scope: CoroutineScope,
    private val streamsFor: suspend (Channel) -> List<LiveStream>,
    private val resolve: suspend (LiveStream) -> LiveStream
) {
    private val appContext = context.applicationContext
    private val baseClient = client

    private val _state = MutableStateFlow<SveTuneState>(SveTuneState.Idle)
    val state: StateFlow<SveTuneState> = _state.asStateFlow()

    private var exo: ExoPlayer? = null
    private var tuneJob: Job? = null
    private var streams: List<LiveStream> = emptyList()
    private var streamIndex = 0
    private var current: Channel? = null

    /** The ExoPlayer, created on first use; the views attach to it. */
    val player: ExoPlayer
        get() = exo ?: buildPlayer().also { exo = it }

    private fun buildPlayer(): ExoPlayer {
        val renderers = DefaultRenderersFactory(appContext)
            // IPTV audio is often AC-3/E-AC-3/MP2: let an extension decoder (ffmpeg AAR) take it when present.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        return ExoPlayer.Builder(appContext, renderers)
            .build()
            .apply {
                playWhenReady = true
                addListener(listener)
            }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val ch = current ?: return
            if (playbackState == Player.STATE_READY) _state.value = SveTuneState.Playing(ch)
        }

        override fun onPlayerError(error: PlaybackException) {
            val ch = current ?: return
            Log.w(TAG, "Stream ${streamIndex + 1}/${streams.size} of ${ch.name} failed: ${error.errorCodeName}")
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                exo?.seekToDefaultPosition()
                exo?.prepare()
                return
            }
            if (streamIndex + 1 < streams.size) {
                streamIndex++
                playCurrentStream(ch)
            } else {
                _state.value = SveTuneState.Failed(ch, describe(error))
            }
        }
    }

    /** Tunes [channel]; a tune already on it is left alone unless [force]. */
    fun tune(channel: Channel, force: Boolean = false) {
        if (!force && current?.key == channel.key && _state.value !is SveTuneState.Failed) return
        tuneJob?.cancel()
        current = channel
        _state.value = SveTuneState.Tuning(channel)
        tuneJob = scope.launch {
            val list = try {
                channel.streams.ifEmpty { streamsFor(channel) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = SveTuneState.Failed(channel, e.message ?: "Zender niet beschikbaar")
                return@launch
            }
            if (list.isEmpty()) {
                _state.value = SveTuneState.Failed(channel, "Geen stream voor deze zender")
                return@launch
            }
            streams = list
            streamIndex = 0
            playCurrentStream(channel)
        }
    }

    /** Next stream of the channel, when it has more than one. */
    fun nextStream() {
        val ch = current ?: return
        if (streams.size < 2) return
        streamIndex = (streamIndex + 1) % streams.size
        playCurrentStream(ch)
    }

    fun retry() {
        current?.let { tune(it, force = true) }
    }

    private fun playCurrentStream(channel: Channel) {
        val raw = streams.getOrNull(streamIndex) ?: return
        tuneJob = scope.launch {
            val stream = try {
                resolve(raw)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                raw
            }
            if (current?.key != channel.key) return@launch
            _state.value = SveTuneState.Tuning(channel)
            val p = player
            val headers = stream.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
            val userAgent = stream.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                ?: DEFAULT_USER_AGENT
            val http = OkHttpDataSource.Factory(baseClient)
                .setUserAgent(userAgent)
                .setDefaultRequestProperties(headers)
            val item = MediaItem.Builder()
                .setUri(stream.url)
                .apply { mimeFor(stream.url)?.let { setMimeType(it) } }
                .setLiveConfiguration(
                    MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(C.TIME_UNSET).build()
                )
                .build()
            val source = DefaultMediaSourceFactory(http).createMediaSource(item)
            p.setMediaSource(source)
            p.prepare()
            p.playWhenReady = true
        }
    }

    /** Stops playback (the screen left), keeping the player for a quick return. */
    fun stop() {
        tuneJob?.cancel()
        current = null
        exo?.stop()
        _state.value = SveTuneState.Idle
    }

    fun release() {
        tuneJob?.cancel()
        current = null
        exo?.removeListener(listener)
        exo?.release()
        exo = null
        _state.value = SveTuneState.Idle
    }

    private fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "De server weigert de stream (HTTP-fout)"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Geen verbinding met de stream"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Stream onleesbaar"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Formaat niet ondersteund op dit apparaat"
        else -> "Afspelen mislukt (${error.errorCodeName})"
    }

    private companion object {
        const val TAG = "SveLivePlayback"
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        fun mimeFor(url: String): String? {
            val path = url.substringBefore('?').lowercase()
            return when {
                path.endsWith(".m3u8") || path.contains("/hls/") -> MimeTypes.APPLICATION_M3U8
                path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
                path.endsWith(".ts") -> MimeTypes.VIDEO_MP2T
                else -> null
            }
        }
    }
}
