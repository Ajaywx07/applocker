package com.example.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        VaultMediaEntity::class,
        VaultFolderEntity::class,
        HiddenNoteEntity::class,
        AuditLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
}

@Database(
    entities = [
        CalcHistoryEntity::class,
        IntruderLogEntity::class,
        PairedDeviceEntity::class,
        CompanionMediaEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class CalcHistoryDatabase : RoomDatabase() {
    abstract fun calcHistoryDao(): CalcHistoryDao
}
