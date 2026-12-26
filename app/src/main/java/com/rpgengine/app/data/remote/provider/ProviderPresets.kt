package com.rpgengine.app.data.remote.provider

data class ProviderPreset(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val chatPath: String,
    val modelsPath: String,
    val fallbackModels: List<String>,
    val supportsVision: Boolean,
    val supportsReasoning: Boolean
) {
    val modelsUrl: String get() = baseUrl.trimEnd('/') + modelsPath
    val chatUrl: String get() = baseUrl.trimEnd('/') + chatPath
    fun canReadImages(model: String): Boolean = when (id) {
        "deepseek" -> model.lowercase() in setOf("deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp")
        else -> supportsVision && !model.contains("-code", true)
    }
}

object ProviderPresets {
    val deepSeek = ProviderPreset(
        id = "deepseek",
        displayName = "DeepSeek",
        baseUrl = "https://api.deepseek.com",
        chatPath = "/chat/completions",
        modelsPath = "/models",
        fallbackModels = listOf("deepseek-flash", "deepseek-v4-pro"),
        supportsVision = true,
        supportsReasoning = true
    )

    val kimi = ProviderPreset(
        id = "kimi",
        displayName = "Kimi / Moonshot",
        baseUrl = "https://api.moonshot.cn/v1",
        chatPath = "/chat/completions",
        modelsPath = "/models",
        fallbackModels = listOf(
            "kimi-k2.7-code",
            "kimi-k3.1-pro",
            "kimi-k3.1-pro-highspeed",
            "kimi-k2.7-code-highspeed",
            "kimi-k2.6",
            "kimi-k3"
        ),
        supportsVision = true,
        supportsReasoning = false
    )

    val mimo = ProviderPreset(
        id = "mimo",
        displayName = "Xiaomi MiMo",
        baseUrl = "https://api.xiaomimimo.com/v1",
        chatPath = "/chat/completions",
        modelsPath = "/models",
        fallbackModels = listOf(
            "mimo-v2.6-flash",
            "mimo-v2.6-pro",
            "mimo-v2.6-pro-ultraspeed"
        ),
        supportsVision = true,
        supportsReasoning = true
    )

    val all = listOf(deepSeek, kimi, mimo)

    fun byId(id: String): ProviderPreset? = all.firstOrNull { it.id == id }
}
