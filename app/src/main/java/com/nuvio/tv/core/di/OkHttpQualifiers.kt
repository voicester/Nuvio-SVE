package com.nuvio.tv.core.di

import javax.inject.Qualifier

// SVE: OkHttp qualifiers used by the Live TV code ported from Nuvio KE.

/** TLS-validating client for fixed endpoints (iptv-org metadata, pack files). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Validated

/** Client for large downloads from user-supplied hosts (playlists, guides). No call timeout. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Download
