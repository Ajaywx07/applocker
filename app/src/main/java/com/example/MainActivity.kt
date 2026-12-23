package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.security.AliasManager
import com.example.core.security.BiometricAuthHelper
import com.example.core.security.BiometricTargetMode
import com.example.ui.calculator.CalculatorScreen
import com.example.ui.calculator.CalculatorViewModel
import com.example.ui.calculator.VaultLaunchTarget
import com.example.ui.theme.RubiVaultTheme
import com.example.ui.vault.VaultActivity

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as RubiVaultApp).container

        setContent {
            val securityState by container.securityPreferences.state.collectAsStateWithLifecycle()
            LaunchedEffect(securityState.activeAlias) {
                AliasManager.applyTaskDescription(this@MainActivity, securityState.activeAlias)
            }
            LaunchedEffect(Unit) {
                container.vaultRepository.syncAllLinkedDevicesNow()
            }
            val calculatorViewModel: CalculatorViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        CalculatorViewModel(
                            pinRouter = container.pinRouter,
                            vaultRepository = container.vaultRepository,
                            securityPreferences = container.securityPreferences
                        )
                    }
                }
            )

            LaunchedEffect(Unit) {
                calculatorViewModel.launchEvents.collect { target ->
                    openVaultActivity(target)
                }
            }

            RubiVaultTheme(
                themeMode = securityState.themeMode,
                accentPreset = securityState.accentPreset
            ) {
                CalculatorScreen(
                    viewModel = calculatorViewModel,
                    canUseBiometric = BiometricAuthHelper.canAuthenticate(this),
                    onBiometricUnlockRequested = {
                        BiometricAuthHelper.showPrompt(
                            activity = this,
                            title = "Unlock Storage",
                            subtitle = "Confirm identity to continue",
                            onSuccess = {
                                val target = if (securityState.biometricTarget == BiometricTargetMode.DECOY) {
                                    VaultLaunchTarget.DECOY
                                } else {
                                    VaultLaunchTarget.PRIMARY
                                }
                                openVaultActivity(target)
                            },
                            onError = { /* Keep calculator visible */ }
                        )
                    }
                )
            }
        }
    }

    private fun openVaultActivity(target: VaultLaunchTarget) {
        val intent = Intent(this, VaultActivity::class.java).apply {
            putExtra(VaultActivity.EXTRA_LAUNCH_TARGET, target.name)
        }
        startActivity(intent)
    }
}
