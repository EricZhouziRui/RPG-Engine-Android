package com.rpgengine.app.data.repository

import android.content.Context
import com.rpgengine.app.data.remote.provider.ModelListParser
import com.rpgengine.app.data.remote.provider.OpenAiCompatibleClient
import com.rpgengine.app.data.remote.provider.ProviderPreset
import com.rpgengine.app.data.remote.provider.ProviderPresets
import com.rpgengine.app.data.security.SecureKeyStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class ProviderRepository(
    context: Context,
    private val client: OpenAiCompatibleClient,
    private val keyStore: SecureKeyStore
) {
    private val prefs = context.getSharedPreferences("provider_selection", Context.MODE_PRIVATE)

    fun providers(): List<ProviderPreset> = ProviderPresets.all

    fun preset(id: String): ProviderPreset = ProviderPresets.byId(id) ?: ProviderPresets.deepSeek

    fun apiKey(providerId: String): String? = keyStore.getProviderKey(providerId)

    fun hasKey(providerId: String): Boolean = keyStore.hasProviderKey(providerId)

    fun maskedKey(providerId: String): String? = keyStore.maskedKey(providerId)

    fun saveKey(providerId: String, apiKey: String) {
        keyStore.putProviderKey(providerId, apiKey)
    }

    fun removeKey(providerId: String) {
        keyStore.removeProviderKey(providerId)
    }

    fun selectedProviderId(): String = prefs.getString(KEY_PROVIDER, ProviderPresets.deepSeek.id)
        ?: ProviderPresets.deepSeek.id

    fun selectedModel(providerId: String = selectedProviderId()): String {
        val preset = preset(providerId)
        return prefs.getString(modelKey(providerId), null)?.takeIf(ModelListParser::isChatModel)
            ?: cachedModels(providerId).firstOrNull()
            ?: preset.fallbackModels.first()
    }

    fun setSelectedProvider(providerId: String) {
        prefs.edit().putString(KEY_PROVIDER, providerId).apply()
        if (!prefs.contains(modelKey(providerId))) {
            prefs.edit().putString(modelKey(providerId), preset(providerId).fallbackModels.first()).apply()
        }
    }

    fun setSelectedModel(providerId: String, model: String) {
        prefs.edit().putString(modelKey(providerId), model).apply()
        setSelectedProvider(providerId)
    }

    fun cachedModels(providerId: String): List<String> {
        val raw = prefs.getString(modelsKey(providerId), null) ?: return emptyList()
        return runCatching {
            Json.parseToJsonElement(raw).jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.filter(ModelListParser::isChatModel)
        }.getOrDefault(emptyList())
    }

    suspend fun scanModels(providerId: String): Result<List<String>> {
        val preset = preset(providerId)
        val key = apiKey(providerId) ?: return Result.failure(IllegalStateException("请先填写 ${preset.displayName} API Key"))
        return client.fetchModels(preset, key).map { models ->
            val resolved = if (models.isEmpty()) preset.fallbackModels else models
            val encodedModels = buildJsonArray { resolved.forEach { add(JsonPrimitive(it)) } }.toString()
            prefs.edit().putString(modelsKey(providerId), encodedModels).apply()
            resolved
        }
    }

    suspend fun scanAvailableModels(): Map<String, List<String>> {
        val results = mutableMapOf<String, List<String>>()
        providers().filter { hasKey(it.id) }.forEach { preset ->
            scanModels(preset.id).getOrNull()?.let { results[preset.id] = it }
        }
        return results
    }

    private fun modelsKey(providerId: String) = "models_$providerId"
    private fun modelKey(providerId: String) = "model_$providerId"

    private companion object {
        const val KEY_PROVIDER = "selected_provider"
    }
}
