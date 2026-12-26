package com.rpgengine.app.data.security

import android.content.Context
import com.rpgengine.app.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

class DebugKeyImporter(
    private val context: Context,
    private val keyStore: SecureKeyStore
) {
    fun importIfPresent(): Boolean {
        if (!BuildConfig.DEBUG) return false
        val source = File(context.filesDir, "provider_keys.import")
        if (!source.exists()) return false

        return runCatching {
            val root = Json.parseToJsonElement(source.readText()).jsonObject
            root.forEach { (providerId, value) ->
                val key = value.jsonPrimitive.content.trim()
                if (key.isNotEmpty()) keyStore.putProviderKey(providerId, key)
            }
            source.delete()
            true
        }.getOrDefault(false)
    }
}
