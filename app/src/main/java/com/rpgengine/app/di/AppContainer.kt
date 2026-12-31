package com.rpgengine.app.di

import android.content.Context
import androidx.room.Room
import com.rpgengine.app.data.export.SessionExportService
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.preferences.AppPreferences
import com.rpgengine.app.data.remote.provider.OpenAiCompatibleClient
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.ProviderRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.data.security.DebugKeyImporter
import com.rpgengine.app.data.security.SecureKeyStore
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.context.ContextAssembler
import com.rpgengine.app.domain.context.DefaultContextAssembler
import com.rpgengine.app.domain.memory.MemoryEngine

class AppContainer(context: Context) {
    val database: AppDatabase = Room.databaseBuilder(
        context,
        AppDatabase::class.java,
        "rpg-engine.db"
    ).build()

    val turns = com.rpgengine.app.ui.screens.chat.TurnRunner(context.applicationContext)
    val preferences = AppPreferences(context)
    val secureKeyStore = SecureKeyStore(context)
    val debugKeyImporter = DebugKeyImporter(context, secureKeyStore)
    val openAiClient = OpenAiCompatibleClient()
    val providerRepository = ProviderRepository(context, openAiClient, secureKeyStore)
    val attachments = com.rpgengine.app.data.attachment.AttachmentStore(context.noBackupFilesDir.resolve("chat-media"))
    val sessionRepository = SessionRepository(database.sessionDao(), database, attachments)
    val messageRepository = MessageRepository(database.messageDao())
    val contextAssembler: ContextAssembler = DefaultContextAssembler()
    val exportService = SessionExportService(database, attachments)
    val director = com.rpgengine.app.domain.director.DirectorService(database, providerRepository, openAiClient)
    val memoryEngine = MemoryEngine(openAiClient, providerRepository, database)
    val chatEngine = ChatEngine(
        sessionRepository = sessionRepository,
        messageRepository = messageRepository,
        providerRepository = providerRepository,
        client = openAiClient,
        contextSnapshotDao = database.contextSnapshotDao(),
        memoryDao = database.memoryDao(),
        rpgStateDao = database.rpgStateDao(),
        memoryEngine = memoryEngine,
        attachmentStore = attachments
    )
}
