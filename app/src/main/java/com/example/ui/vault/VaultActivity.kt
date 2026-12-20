package com.example.ui.vault

import android.app.Activity
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.RubiVaultApp
import com.example.core.data.local.VaultMediaEntity
import com.example.core.security.SecureActivityGuard
import com.example.core.security.VaultMode
import com.example.ui.calculator.VaultLaunchTarget
import com.example.ui.master.MasterConsoleRoute
import com.example.ui.theme.RubiVaultTheme
import kotlin.math.sqrt

/**
 * Protected Activity hosting the full CalcVault Dashboard Hub, Photos, Videos,
 * Locked Files, MediaViewer, Settings Hub, and Master Multi-Device Console.
 *
 * Anti-Leak & Background Hygiene:
 * - Honors FLAG_SECURE toggle (enabled by default) to block screenshots and recents previews.
 * - Clears decrypted Bitmaps/buffers immediately on onPause() and onStop().
 * - Finishes immediately when autoLockSeconds == 0 so returning from Home/Recents always lands
 *   on the disguised Calculator.
 * - Suppresses auto-finish strictly during transient system Pickers / SAF / DeleteConsent flows.
 */
class VaultActivity : FragmentActivity(), SensorEventListener {

    private var activeViewModel: VaultViewModel? = null
    private var isSuppressingAutoFinish: Boolean = false
    private var lastBackgroundTimestampMs: Long = 0L

    private var pendingDeleteCount: Int = 0
    private var pendingDeleteEncryptedCount: Int = 0

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var hasSeenUprightPosture: Boolean = false
    private var consecutiveFaceDownReadings: Int = 0

    private val deleteOriginalsConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        isSuppressingAutoFinish = false
        val granted = result.resultCode == Activity.RESULT_OK
        activeViewModel?.onOriginalDeleteConsentResult(
            granted = granted,
            deletedCount = pendingDeleteCount,
            encryptedCount = pendingDeleteEncryptedCount
        )
        pendingDeleteCount = 0
        pendingDeleteEncryptedCount = 0
    }

    private val hidePhotosPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        isSuppressingAutoFinish = false
        if (uris.isNotEmpty()) {
            activeViewModel?.importMedia(uris, folderOverride = "General")
        }
    }

    private val hidePhotosGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        isSuppressingAutoFinish = false
        if (uris.isNotEmpty()) {
            activeViewModel?.importMedia(uris, folderOverride = "General")
        }
    }

    private val hideVideosPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        isSuppressingAutoFinish = false
        if (uris.isNotEmpty()) {
            activeViewModel?.importMedia(uris, folderOverride = "Videos")
        }
    }

    private val hideVideosGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        isSuppressingAutoFinish = false
        if (uris.isNotEmpty()) {
            activeViewModel?.importMedia(uris, folderOverride = "Videos")
        }
    }

    private val lockFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        isSuppressingAutoFinish = false
        if (uris.isNotEmpty()) {
            activeViewModel?.importDocuments(uris)
        }
    }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        isSuppressingAutoFinish = false
        val item = activeViewModel?.pendingExportFile?.value
        if (uri != null && item != null) {
            activeViewModel?.unlockAndExportDocument(item, uri)
        } else {
            activeViewModel?.markPendingDocumentExport(null)
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        isSuppressingAutoFinish = false
        if (uri != null) {
            activeViewModel?.exportEncryptedBackup(uri)
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        isSuppressingAutoFinish = false
        if (uri != null) {
            activeViewModel?.importEncryptedBackup(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val container = (application as RubiVaultApp).container
        if (container.securityPreferences.state.value.flagSecureEnabled) {
            SecureActivityGuard.enableFlagSecure(this)
        } else {
            SecureActivityGuard.disableFlagSecure(this)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val launchTarget = resolveLaunchTarget(intent)
        val mode = if (launchTarget == VaultLaunchTarget.DECOY) VaultMode.DECOY else VaultMode.PRIMARY
        val startInMaster = launchTarget == VaultLaunchTarget.MASTER_CONSOLE

        setContent {
            val securityState by container.securityPreferences.state.collectAsStateWithLifecycle()
            LaunchedEffect(securityState.flagSecureEnabled) {
                applyFlagSecure(securityState.flagSecureEnabled)
            }

            val vaultViewModel: VaultViewModel = viewModel(
                key = "${mode.name}_$startInMaster",
                factory = viewModelFactory {
                    initializer {
                        VaultViewModel(
                            mode = mode,
                            vaultRepository = container.vaultRepository,
                            securityPreferences = container.securityPreferences,
                            startInMasterConsole = startInMaster
                        )
                    }
                }
            )
            activeViewModel = vaultViewModel

            LaunchedEffect(vaultViewModel) {
                vaultViewModel.deleteRequests.collect { req ->
                    pendingDeleteCount = req.count
                    pendingDeleteEncryptedCount = req.encryptedCount
                    isSuppressingAutoFinish = true
                    deleteOriginalsConsentLauncher.launch(
                        IntentSenderRequest.Builder(req.intentSender).build()
                    )
                }
            }

            val destination by vaultViewModel.destination.collectAsStateWithLifecycle()
            val viewerItemId by vaultViewModel.viewerItemId.collectAsStateWithLifecycle()
            val showFakeCrash by vaultViewModel.showFakeCrashOverlay.collectAsStateWithLifecycle()

            RubiVaultTheme(
                themeMode = securityState.themeMode,
                accentPreset = securityState.accentPreset
            ) {
                when (destination) {
                    VaultDestination.DASHBOARD -> VaultDashboardScreen(
                        viewModel = vaultViewModel,
                        onHidePhotosFromPicker = { launchHidePhotosPicker() },
                        onHidePhotosFromGallery = { launchHidePhotosGallery() },
                        onHideVideosFromPicker = { launchHideVideosPicker() },
                        onHideVideosFromGallery = { launchHideVideosGallery() },
                        onLockFiles = { launchLockFilesPicker() },
                        onExportDocument = { item -> launchExportDocument(item) },
                        onExportBackup = { launchBackupExport() },
                        onLockAndExit = { lockAndFinishImmediately() }
                    )

                    VaultDestination.VIEWER -> {
                        val itemId = viewerItemId
                        if (itemId != null) {
                            MediaViewerScreen(
                                viewModel = vaultViewModel,
                                initialItemId = itemId
                            )
                        } else {
                            vaultViewModel.navigateTo(VaultDestination.DASHBOARD)
                        }
                    }

                    VaultDestination.SETTINGS_GATE -> SettingsPinGateScreen(
                        showFakeCrash = showFakeCrash,
                        onDismissFakeCrash = { vaultViewModel.dismissFakeCrash() },
                        onVerified = { pin -> vaultViewModel.verifySettingsGate(pin) },
                        onBack = { vaultViewModel.navigateTo(VaultDestination.DASHBOARD) }
                    )

                    VaultDestination.SETTINGS -> SettingsHubScreen(
                        viewModel = vaultViewModel,
                        onBack = { vaultViewModel.navigateTo(VaultDestination.DASHBOARD) },
                        onExportBackup = { launchBackupExport() },
                        onImportBackup = { launchBackupImport() },
                        onFlagSecureChanged = { enabled -> applyFlagSecure(enabled) },
                        onPanicComplete = { lockAndFinishImmediately() }
                    )

                    VaultDestination.MASTER_CONSOLE -> MasterConsoleRoute(
                        vaultRepository = container.vaultRepository,
                        securityPreferences = container.securityPreferences,
                        vaultRelayClient = container.vaultRelayClient,
                        onSuppressAutoFinish = { suppress -> isSuppressingAutoFinish = suppress },
                        onBack = {
                            if (startInMaster) lockAndFinishImmediately()
                            else vaultViewModel.navigateTo(VaultDestination.DASHBOARD)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun applyFlagSecure(enabled: Boolean) {
        if (enabled) SecureActivityGuard.enableFlagSecure(this)
        else SecureActivityGuard.disableFlagSecure(this)
    }

    private fun resolveLaunchTarget(intent: Intent?): VaultLaunchTarget {
        val name = intent?.getStringExtra(EXTRA_LAUNCH_TARGET) ?: VaultLaunchTarget.PRIMARY.name
        return VaultLaunchTarget.entries.firstOrNull { it.name == name } ?: VaultLaunchTarget.PRIMARY
    }

    private fun launchHidePhotosPicker() {
        isSuppressingAutoFinish = true
        hidePhotosPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun launchHidePhotosGallery() {
        isSuppressingAutoFinish = true
        hidePhotosGalleryLauncher.launch(arrayOf("image/*"))
    }

    private fun launchHideVideosPicker() {
        isSuppressingAutoFinish = true
        hideVideosPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    private fun launchHideVideosGallery() {
        isSuppressingAutoFinish = true
        hideVideosGalleryLauncher.launch(arrayOf("video/*"))
    }

    private fun launchLockFilesPicker() {
        isSuppressingAutoFinish = true
        lockFilesLauncher.launch(arrayOf("*/*"))
    }

    private fun launchExportDocument(item: VaultMediaEntity) {
        activeViewModel?.markPendingDocumentExport(item)
        isSuppressingAutoFinish = true
        exportDocumentLauncher.launch(item.title)
    }

    private fun launchBackupExport() {
        isSuppressingAutoFinish = true
        exportBackupLauncher.launch("calcvault_backup_${System.currentTimeMillis()}.rvbackup")
    }

    private fun launchBackupImport() {
        isSuppressingAutoFinish = true
        importBackupLauncher.launch(arrayOf("application/octet-stream", "*/*"))
    }

    private fun lockAndFinishImmediately() {
        activeViewModel?.wipeMemoryCaches()
        finishAndRemoveTask()
    }

    override fun onStart() {
        super.onStart()
        val autoLockSec = (application as RubiVaultApp).container.securityPreferences.state.value.autoLockSeconds
        if (lastBackgroundTimestampMs > 0L && autoLockSec > 0) {
            val elapsedMs = System.currentTimeMillis() - lastBackgroundTimestampMs
            if (elapsedMs >= autoLockSec * 1000L) {
                lockAndFinishImmediately()
                return
            }
        }
        lastBackgroundTimestampMs = 0L
    }

    override fun onResume() {
        super.onResume()
        hasSeenUprightPosture = false
        consecutiveFaceDownReadings = 0
        val prefs = (application as RubiVaultApp).container.securityPreferences.state.value
        if (prefs.shakeToCloseEnabled || prefs.faceDownAutoLockEnabled) {
            accelerometer?.let { sensor ->
                sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
        activeViewModel?.wipeMemoryCaches()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!isSuppressingAutoFinish) {
            val autoLockSec = (application as RubiVaultApp).container.securityPreferences.state.value.autoLockSeconds
            if (autoLockSec == 0) {
                lockAndFinishImmediately()
            } else {
                activeViewModel?.wipeMemoryCaches()
                lastBackgroundTimestampMs = System.currentTimeMillis()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        activeViewModel?.wipeMemoryCaches()
        if (!isSuppressingAutoFinish && !isChangingConfigurations) {
            val autoLockSec = (application as RubiVaultApp).container.securityPreferences.state.value.autoLockSeconds
            if (autoLockSec == 0) {
                finishAndRemoveTask()
            } else if (lastBackgroundTimestampMs == 0L) {
                lastBackgroundTimestampMs = System.currentTimeMillis()
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val prefs = (application as RubiVaultApp).container.securityPreferences.state.value
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        if (prefs.shakeToCloseEnabled) {
            val magnitude = sqrt(x * x + y * y + z * z)
            if (magnitude > 23.5f) {
                lockAndFinishImmediately()
                return
            }
        }

        if (prefs.faceDownAutoLockEnabled) {
            if (z > 2.5f) {
                hasSeenUprightPosture = true
                consecutiveFaceDownReadings = 0
            } else if (hasSeenUprightPosture && z < -8.5f) {
                consecutiveFaceDownReadings++
                if (consecutiveFaceDownReadings >= 3) {
                    lockAndFinishImmediately()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        const val EXTRA_LAUNCH_TARGET = "extra_launch_target"
    }
}
