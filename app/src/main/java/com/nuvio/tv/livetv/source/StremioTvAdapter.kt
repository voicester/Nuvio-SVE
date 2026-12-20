package com.nuvio.tv.livetv.source

import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.livetv.model.Channel
import com.nuvio.tv.livetv.model.LiveStream
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** A Stremio addon's usable live catalogs, read from its manifest. */
data class StremioTvManifest(val name: String, val catalogs: List<CatalogDescriptor>)

/**
 * SVE: Stremio `tv` addons as a Live TV source are not supported in Nuvio SVE (the KE version reads
 * addon JSON with kotlinx DTOs that the official NuvioTV codebase models with Moshi). The API is
 * kept so [LiveSourceManager] compiles unchanged; every call refuses with a readable reason.
 * Xtream logins, M3U playlists and XMLTV guides are unaffected.
 */
@Singleton
class StremioTvAdapter @Inject constructor(@Suppress("unused") private val fetcher: SourceFetcher) {

    fun readManifest(@Suppress("UNUSED_PARAMETER") body: InputStream): StremioTvManifest =
        throw SourceFetchException(NOT_SUPPORTED)

    suspend fun channels(
        @Suppress("UNUSED_PARAMETER") sourceId: String,
        @Suppress("UNUSED_PARAMETER") manifestUrl: String,
        @Suppress("UNUSED_PARAMETER") manifest: StremioTvManifest
    ): List<Channel> = emptyList()

    suspend fun streams(
        @Suppress("UNUSED_PARAMETER") manifestUrl: String,
        @Suppress("UNUSED_PARAMETER") providerId: String
    ): List<LiveStream> = emptyList()

    companion object {
        const val TV = "tv"
        const val MAX_CHANNELS = 5_000
        const val MAX_PAGES = 50
        const val NO_TV_CATALOG = "This addon has no TV channel catalog"
        const val NOT_SUPPORTED = "Stremio TV-addons worden in Nuvio SVE niet ondersteund als Live TV-bron"

        /** `stremio://host/...` (the install-link form) is the same addon over https. */
        fun normalizeUrl(raw: String): String {
            val t = raw.trim()
            return if (t.startsWith("stremio://", ignoreCase = true)) "https://" + t.substring("stremio://".length) else t
        }

        internal fun baseOf(manifestUrl: String): HttpUrl {
            val url = manifestUrl.toHttpUrlOrNull() ?: throw SourceFetchException("Not a web address")
            val segments = url.pathSegments.dropLast(1).filter { it.isNotEmpty() }
            val b = url.newBuilder().fragment(null).encodedPath("/")
            segments.forEach { b.addPathSegment(it) }
            return b.build()
        }
    }
}
