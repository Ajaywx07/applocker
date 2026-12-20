package com.example

import android.app.Application
import com.example.core.calculator.PinRouter
import com.example.core.data.local.VaultDatabaseSwitcher
import com.example.core.data.local.VaultRepository
import com.example.core.data.remote.VaultRelayClient
import com.example.core.security.CryptoVaultManager
import com.example.core.security.SecurityPreferences

/**
 * Simple manual DI container on Application to keep startup fast and transparent
 * without heavy runtime reflection overhead.
 */
class AppContainer(application: Application) {
    val securityPreferences = SecurityPreferences(application)
    val pinRouter = PinRouter(securityPreferences)
    val cryptoVaultManager = CryptoVaultManager(application)
    val databaseSwitcher = VaultDatabaseSwitcher(application)
    val vaultRelayClient = VaultRelayClient(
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
}

class RubiVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
