package com.example

import android.app.Application
import com.example.core.calculator.PinRouter
import com.example.core.data.local.VaultDatabaseSwitcher
import com.example.core.data.local.VaultRepository
import com.example.core.data.remote.RelaySyncSignal
import com.example.core.data.remote.VaultRelayClient
import com.example.core.security.CryptoVaultManager
import com.example.core.security.SecurityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Simple manual DI container on Application to keep startup fast and transparent
 * without heavy runtime reflection overhead.
 */
class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val securityPreferences = SecurityPreferences(application)
    val pinRouter = PinRouter(securityPreferences)
    val cryptoVaultManager = CryptoVaultManager(application)
    val databaseSwitcher = VaultDatabaseSwitcher(application)
    val vaultRelayClient = VaultRelayClient(
        context = application,
        databaseSwitcher = databaseSwitcher,
        securityPreferences = securityPreferences
    )
    val vaultRepository = VaultRepository(
        context = application,
        cryptoVaultManager = cryptoVaultManager,
        databaseSwitcher = databaseSwitcher,
        securityPreferences = securityPreferences,
        vaultRelayClient = vaultRelayClient
    )

    fun startRealTimeSync() {
        vaultRelayClient.startAutoSyncLifecycle()
        appScope.launch {
            vaultRelayClient.signals.collect { signal ->
                when (signal) {
                    is RelaySyncSignal.Reconnected -> {
                        vaultRepository.syncAllLinkedDevicesNow()
                    }
                    is RelaySyncSignal.IncomingRemoteUpdate -> {
                        vaultRepository.ingestRelayFrame(signal.rawPayload)
                    }
                }
            }
        }
    }
}

class RubiVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        com.example.core.security.AliasManager.ensurePersistedAliasApplied(
            this,
            container.securityPreferences.state.value.activeAlias
        )
        container.startRealTimeSync()
    }
}
