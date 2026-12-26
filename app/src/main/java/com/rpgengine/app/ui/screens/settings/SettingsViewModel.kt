package com.rpgengine.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rpgengine.app.data.local.preferences.AppPreferences
import com.rpgengine.app.data.local.preferences.ThemeMode
import com.rpgengine.app.data.remote.provider.ProviderPreset
import com.rpgengine.app.data.repository.ProviderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProviderUiState(
    val preset: ProviderPreset,
    val hasKey: Boolean,
    val maskedKey: String?,
    val models: List<String>,
    val selectedModel: String,
    val scanning: Boolean = false
)

data class SettingsUiState(
    val providers: List<ProviderUiState> = emptyList(),
    val selectedProviderId: String = "deepseek",
    val message: String? = null,
    val scanningAll: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

class SettingsViewModel(
    private val repository: ProviderRepository,
    private val preferences: AppPreferences
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        reload()
        viewModelScope.launch {
            preferences.themeMode.collect { mode -> _state.update { it.copy(themeMode = mode) } }
        }
    }

    fun reload(message: String? = null) {
        _state.update { current ->
            current.copy(
                providers = repository.providers().map { preset ->
                    val models = repository.cachedModels(preset.id).ifEmpty { preset.fallbackModels }
                    ProviderUiState(
                        preset = preset,
                        hasKey = repository.hasKey(preset.id),
                        maskedKey = repository.maskedKey(preset.id),
                        models = models,
                        selectedModel = repository.selectedModel(preset.id)
                    )
                },
                selectedProviderId = repository.selectedProviderId(),
                message = message
            )
        }
    }

    fun saveKey(providerId: String, key: String, done: (() -> Unit)? = null) {
        if (key.isBlank()) return
        repository.saveKey(providerId, key)
        reload("API Key 已加密保存")
        scan(providerId)
        done?.invoke()
    }

    fun saveThemeMode(mode: ThemeMode) = viewModelScope.launch {
        preferences.setThemeMode(mode)
        _state.update { it.copy(themeMode = mode) }
    }

    fun selectProvider(providerId: String) {
        repository.setSelectedProvider(providerId)
        reload()
    }

    fun selectModel(providerId: String, model: String) {
        repository.setSelectedModel(providerId, model)
        reload()
    }

    fun scan(providerId: String) = viewModelScope.launch {
        _state.update { current ->
            current.copy(providers = current.providers.map {
                if (it.preset.id == providerId) it.copy(scanning = true) else it
            })
        }
        val result = repository.scanModels(providerId)
        reload(result.exceptionOrNull()?.message ?: "模型列表已更新")
    }

    fun scanAll() = viewModelScope.launch {
        _state.update { it.copy(scanningAll = true) }
        val errors = repository.providers().filter { repository.hasKey(it.id) }.mapNotNull { preset -> repository.scanModels(preset.id).exceptionOrNull() }
        _state.update { it.copy(scanningAll = false) }
        reload(if (errors.isEmpty()) "全部模型列表已更新" else errors.first().message)
    }

    companion object {
        fun factory(repository: ProviderRepository, preferences: AppPreferences) = viewModelFactory {
            initializer { SettingsViewModel(repository, preferences) }
        }
    }
}
