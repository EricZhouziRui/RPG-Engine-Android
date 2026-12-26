package com.rpgengine.app

import android.app.Application
import com.rpgengine.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RpgEngineApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appContainer = AppContainer(this)
        appContainer.debugKeyImporter.importIfPresent()
        val startedAt = System.currentTimeMillis()
        appScope.launch {
            appContainer.database.messageDao().recoverInterrupted(startedAt)
            appContainer.providerRepository.scanAvailableModels()
        }
    }
}
