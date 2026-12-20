package com.nuvio.tv.livetv.data

import kotlinx.serialization.json.Json

/** SVE: the wire JSON config KE's com.nuvio.tv.livetv.data.LiveTvJson.wire gave the Live TV parsers. */
object LiveTvJson {
    val wire: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }
}
