package com.example.core.data.local

import android.content.Context
import androidx.room.Room
import com.example.core.security.VaultMode

/**
 * Physically isolates Real (Primary), Fake (Decoy), and paired Remote Device databases
 * so Decoy mode never touches or exposes primary vault metadata.
 */
class VaultDatabaseSwitcher(private val context: Context) {

    private val appContext = context.applicationContext
    private val dbCache = mutableMapOf<String, VaultDatabase>()

    val calcHistoryDatabase: CalcHistoryDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            CalcHistoryDatabase::class.java,
            "rubivault_calc_history.db"
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    @Synchronized
    fun getDatabase(mode: VaultMode): VaultDatabase {
        val dbName = when (mode) {
            VaultMode.PRIMARY -> "rubivault_primary.db"
            VaultMode.DECOY -> "rubivault_decoy.db"
        }
        return getOrCreateDb(dbName)
    }

    @Synchronized
    fun getRemoteDeviceDatabase(deviceId: String): VaultDatabase {
        val safeId = deviceId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return getOrCreateDb("rubivault_device_$safeId.db")
    }

    private fun getOrCreateDb(dbName: String): VaultDatabase {
        return dbCache.getOrPut(dbName) {
            Room.databaseBuilder(
                appContext,
                VaultDatabase::class.java,
                dbName
            ).fallbackToDestructiveMigration(dropAllTables = true).build()
        }
    }

    @Synchronized
    fun closeAndClearCache() {
        dbCache.values.forEach { it.close() }
        dbCache.clear()
    }
}
