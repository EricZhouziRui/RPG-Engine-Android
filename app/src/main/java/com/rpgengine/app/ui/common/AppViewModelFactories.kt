package com.rpgengine.app.ui.common

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.ui.screens.chat.ChatViewModel
import com.rpgengine.app.ui.screens.home.SessionListViewModel
import com.rpgengine.app.ui.screens.settings.SettingsViewModel

object AppViewModelFactories {
    fun sessions(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { SessionListViewModel(container.sessionRepository) }
    }

    fun settings(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { SettingsViewModel(container.providerRepository, container.preferences) }
    }

    fun chat(container: AppContainer, sessionId: String): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            ChatViewModel(
                sessionId = sessionId,
                sessionRepository = container.sessionRepository,
                messageRepository = container.messageRepository,
                providerRepository = container.providerRepository,
                chatEngine = container.chatEngine,
                runner = container.turns
            )
        }
    }
}
