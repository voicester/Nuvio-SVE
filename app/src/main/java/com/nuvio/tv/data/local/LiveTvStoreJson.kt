package com.nuvio.tv.data.local

// SVE: subset of Nuvio KE's LocalStoreJson (GPL-3.0) used by the ported Live TV stores.

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalSerializationApi::class)
internal val localStoreJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

internal fun encodeStringList(values: List<String>): String =
    JsonArray(values.map(::JsonPrimitive)).toString()

internal fun decodeStringList(json: String): List<String>? =
    runCatching { localStoreJson.decodeFromString(ListSerializer(String.serializer()), json) }.getOrNull()
