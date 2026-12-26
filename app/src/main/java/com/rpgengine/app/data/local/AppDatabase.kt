package com.rpgengine.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.rpgengine.app.data.local.dao.*
import com.rpgengine.app.data.local.entity.*

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        SummaryEntity::class,
        MemoryNodeEntity::class,
        MemoryLinkEntity::class,
        EventChainEntity::class,
        SceneStateEntity::class,
        CharacterStateEntity::class,
        PlotThreadEntity::class,
        BoundaryEntity::class,
        ProviderEntity::class,
        PresetEntity::class,
        ContextSnapshotEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun rpgStateDao(): RpgStateDao
    abstract fun providerDao(): ProviderDao
    abstract fun contextSnapshotDao(): ContextSnapshotDao
}
