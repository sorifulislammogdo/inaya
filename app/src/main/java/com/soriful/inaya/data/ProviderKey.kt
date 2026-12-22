// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

import org.json.JSONArray
import org.json.JSONObject

/** One API key in a provider's key pool. */
data class ProviderKey(
    val id: String,
    val value: String,
    val enabled: Boolean = true,
    val label: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("value", value)
        .put("enabled", enabled)
        .put("label", label)

    companion object {
        fun fromJson(o: JSONObject): ProviderKey? {
            val v = o.optString("value").trim()
            if (v.isBlank()) return null
            return ProviderKey(
                id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                value = v,
                enabled = o.optBoolean("enabled", true),
                label = o.optString("label").trim()
            )
        }

        fun listFromJson(json: String?): List<ProviderKey> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { fromJson(arr.optJSONObject(it) ?: return@mapNotNull null) }
            }.getOrDefault(emptyList())
        }

        fun listToJson(list: List<ProviderKey>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }
    }
}