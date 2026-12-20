package com.nuvio.tv.livetv.di

import com.nuvio.tv.core.di.Download
import com.nuvio.tv.core.di.Validated
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * SVE: the two OkHttp clients the Live TV code ported from Nuvio KE asks for. Kept apart from the
 * official NuvioTV NetworkModule so upstream merges stay conflict-free.
 */
@Module
@InstallIn(SingletonComponent::class)
object LiveTvModule {

    /**
     * Playlists, guides and Xtream API calls on user-supplied hosts. No call timeout: a large
     * playlist or XMLTV guide can take minutes to stream; [com.nuvio.tv.livetv.source.SourceFetcher]
     * applies its own caps.
     */
    @Provides
    @Singleton
    @Download
    fun provideLiveTvDownloadClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Fixed endpoints (iptv-org metadata, free broadcaster resolvers) with platform TLS validation. */
    @Provides
    @Singleton
    @Validated
    fun provideLiveTvValidatedClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
}
