package com.example.ui.vault

import android.os.Build
import androidx.activity.compose.BackHandler
import com.example.BuildConfig
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.security.AliasGroup
import com.example.core.security.AliasManager
import com.example.core.security.BiometricAuthHelper
import com.example.core.security.BiometricTargetMode
import com.example.core.security.LauncherAliasOption
import com.example.core.security.VaultMode
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PinDialogKind { PRIMARY, DECOY }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsHubScreen(
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onFlagSecureChanged: (Boolean) -> Unit,
    onPanicComplete: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val state by viewModel.securityState.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val intruderLogs by viewModel.intruderLogs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val isDecoy = viewModel.mode == VaultMode.DECOY
    val bioAvailable = remember { BiometricAuthHelper.canAuthenticate(context) }

    var activePinDialog by remember { mutableStateOf<PinDialogKind?>(null) }
    var showDisableCurrentPinWarning by remember { mutableStateOf(false) }
    var showPanicConfirm by remember { mutableStateOf(false) }
    var showAuditDialog by remember { mutableStateOf(false) }
    var showIntruderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.syncActiveAliasFromSystem(context)
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = { Text(stringResource(R.string.settings_title)) }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Security & PINs (Primary & Decoy only — Master PIN never shown or editable)
                item {
                    SectionCard(title = "Security & PINs", icon = Icons.Default.Password) {
                        SettingActionRow(
                            title = "Change Primary PIN",
                            subtitle = if (state.hasPrimaryPin) {
                                "Configured · Salted PBKDF2-HMAC-SHA256"
                            } else {
                                "Not configured yet"
                            },
                            actionLabel = "Edit",
                            tag = "btn_edit_primary_pin",
                            onClick = { activePinDialog = PinDialogKind.PRIMARY }
                        )
                        if (!isDecoy) {
                            SectionDivider()
                            SettingActionRow(
                                title = "Fake (Decoy) Password",
                                subtitle = if (state.hasDecoyPin) {
                                    "Active · opens isolated empty decoy vault"
                                } else {
                                    "Optional · opens decoy vault when typed on calculator"
                                },
                                actionLabel = if (state.hasDecoyPin) "Manage" else "Set",
                                tag = "btn_edit_decoy_pin",
                                onClick = { activePinDialog = PinDialogKind.DECOY }
                            )
                        }
                        SectionDivider()
                        SettingToggleRow(
                            title = "Lock Settings Separately",
                            subtitle = "Require entering your PIN again when tapping Settings inside the vault",
                            checked = state.requirePinForSettings,
                            tag = "toggle_require_pin_settings",
                            onCheckedChange = { viewModel.setRequirePinForSettings(it) }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Anti-Screenshot Protection (FLAG_SECURE)",
                            subtitle = "Blocks screenshots, screen recording, and recents previews on vault screens",
                            checked = state.flagSecureEnabled,
                            tag = "toggle_flag_secure",
                            onCheckedChange = { enabled ->
                                viewModel.setFlagSecureEnabled(enabled)
                                onFlagSecureChanged(enabled)
                            }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Require Current PIN for Changes",
                            subtitle = "Default ON to prevent unattended PIN replacement",
                            checked = state.requireCurrentPinToChange,
                            tag = "toggle_require_current_pin",
                            onCheckedChange = { checked ->
                                if (!checked) showDisableCurrentPinWarning = true
                                else viewModel.setRequireCurrentPin(true)
                            }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Biometric Unlock",
                            subtitle = if (bioAvailable) {
                                "Opens: ${state.biometricTarget.label}"
                            } else {
                                "No fingerprint or face biometric enrolled"
                            },
                            checked = state.biometricEnabled,
                            enabled = bioAvailable,
                            tag = "toggle_biometric",
                            onCheckedChange = { enabled ->
                                viewModel.setBiometric(enabled, state.biometricTarget)
                            }
                        )
                        if (state.biometricEnabled && !isDecoy) {
                            FlowRow(
                                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BiometricTargetMode.entries.forEach { target ->
                                    FilterChip(
                                        selected = state.biometricTarget == target,
                                        onClick = { viewModel.setBiometric(true, target) },
                                        label = { Text("Map to: ${target.label}") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Fingerprint,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("bio_target_${target.name.lowercase()}")
                                    )
                                }
                            }
                        }
                        SectionDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Auto-Lock Timeout", style = MaterialTheme.typography.titleSmall)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            listOf(
                                0 to "Instant",
                                30 to "30s",
                                60 to "1 min",
                                300 to "5 min"
                            ).forEach { (sec, label) ->
                                FilterChip(
                                    selected = state.autoLockSeconds == sec,
                                    onClick = { viewModel.setAutoLockSeconds(sec) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("autolock_$sec")
                                )
                            }
                        }
                        SectionDivider()
                        SettingToggleRow(
                            title = "Intruder Attempt Logging",
                            subtitle = "Records failed vault/settings unlock attempts with timestamps",
                            checked = state.intruderAlertEnabled,
                            tag = "toggle_intruder_alert",
                            onCheckedChange = { viewModel.setIntruderAlertEnabled(it) }
                        )
                        SettingActionRow(
                            title = "Failed Access Log",
                            subtitle = "${intruderLogs.size} failed attempt(s) recorded",
                            actionLabel = "Inspect",
                            tag = "btn_view_intruder_logs",
                            onClick = { showIntruderDialog = true }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Panic / Duress Wipe",
                            subtitle = "Allows instant shredding of this vault namespace",
                            checked = state.duressWipeEnabled,
                            tag = "toggle_duress_wipe",
                            onCheckedChange = { viewModel.setDuressWipeEnabled(it) }
                        )
                        if (state.duressWipeEnabled) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { showPanicConfirm = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("btn_trigger_panic_wipe")
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Panic Wipe Current Vault")
                            }
                        }
                    }
                }

                // 2. Stealth & Disguise
                item {
                    SectionCard(title = "Stealth & Disguise", icon = Icons.Default.VisibilityOff) {
                        Text("Extended App Icon Switcher (10 Icons)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Switches the active Android <activity-alias> immediately without closing the app and persists across reboots. Most launchers refresh within 1–5s; some OEM launchers update after returning Home.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                        )
                        val activeComponentName = remember(state.activeAlias) {
                            AliasManager.resolveComponentName(context, state.activeAlias).className
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "ACTIVE ALIAS: ${state.activeAlias.label} ($activeComponentName)",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }

                        val neutralAliases = remember {
                            LauncherAliasOption.entries.filter { it.group == AliasGroup.NEUTRAL }
                        }
                        val personalAliases = remember {
                            LauncherAliasOption.entries.filter { it.group == AliasGroup.PERSONAL }
                        }

                        val onAliasSelected: (LauncherAliasOption) -> Unit = { alias ->
                            val result = viewModel.applyLauncherAlias(context, alias)
                            coroutineScope.launch {
                                if (result.success) {
                                    snackbarHostState.showSnackbar(
                                        "Launcher icon switched to '${alias.label}' (${result.activeLauncherCount} active · persists across reboots)"
                                    )
                                } else {
                                    snackbarHostState.showSnackbar(
                                        result.errorMessage ?: "Could not switch launcher icon"
                                    )
                                }
                            }
                        }

                        Text(
                            text = "NEUTRAL & CALCULATOR (5)",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        AliasIconGrid(
                            aliases = neutralAliases,
                            activeAlias = state.activeAlias,
                            onSelect = onAliasSelected
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "CUSTOM / GIRLFRIEND PORTRAITS (5)",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        AliasIconGrid(
                            aliases = personalAliases,
                            activeAlias = state.activeAlias,
                            onSelect = onAliasSelected
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        SectionDivider()
                        SettingToggleRow(
                            title = "Fake Crash Screen",
                            subtitle = "Displays a realistic calculator crash prompt after 3 wrong Settings PIN tries",
                            checked = state.fakeCrashEnabled,
                            tag = "toggle_fake_crash",
                            onCheckedChange = { viewModel.setFakeCrashEnabled(it) }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Shake-to-Close Vault",
                            subtitle = "Immediately locks vault and returns to Calculator when device is shaken",
                            checked = state.shakeToCloseEnabled,
                            tag = "toggle_shake_to_close",
                            onCheckedChange = { viewModel.setShakeToCloseEnabled(it) }
                        )
                        SectionDivider()
                        SettingToggleRow(
                            title = "Face-Down Auto-Lock",
                            subtitle = "Immediately exits vault if device is placed screen-down",
                            checked = state.faceDownAutoLockEnabled,
                            tag = "toggle_face_down_lock",
                            onCheckedChange = { viewModel.setFaceDownAutoLockEnabled(it) }
                        )
                    }
                }

                // 3. Vault & Media Controls
                item {
                    SectionCard(title = "Vault & Media Controls", icon = Icons.Default.Storage) {
                        Text("Trash / Recycle Bin Retention", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            listOf(7 to "7 Days", 14 to "14 Days", 30 to "30 Days", 0 to "Never").forEach { (days, label) ->
                                FilterChip(
                                    selected = state.trashRetentionDays == days,
                                    onClick = { viewModel.setTrashRetentionDays(days) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("trash_retention_$days")
                                )
                            }
                        }
                        SectionDivider()
                        Text(
                            text = "Decrypted Thumbnail Resolution",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            listOf(
                                400 to "Fast (400px)",
                                720 to "Balanced (720px)",
                                1080 to "Crisp (1080px)"
                            ).forEach { (px, label) ->
                                FilterChip(
                                    selected = state.thumbnailQualityPx == px,
                                    onClick = { viewModel.setThumbnailQualityPx(px) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("thumb_quality_$px")
                                )
                            }
                        }
                        SectionDivider()
                        SettingActionRow(
                            title = "Encrypted Local Backup",
                            subtitle = "Export all active vault items into an AES-256-GCM .rvbackup archive",
                            actionLabel = "Export",
                            tag = "btn_export_backup",
                            onClick = onExportBackup
                        )
                        SettingActionRow(
                            title = "Restore Encrypted Backup",
                            subtitle = "Import items from an encrypted .rvbackup archive created on this device",
                            actionLabel = "Restore",
                            tag = "btn_import_backup",
                            onClick = onImportBackup
                        )
                        SectionDivider()
                        // Storage usage breakdown card
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Storage Breakdown", style = MaterialTheme.typography.labelLarge)
                                BreakdownLine("Photos (${diagnostics?.photoCount ?: 0})", formatBytes(diagnostics?.photoBytes ?: 0L))
                                BreakdownLine("Videos (${diagnostics?.videoCount ?: 0})", formatBytes(diagnostics?.videoBytes ?: 0L))
                                BreakdownLine("Locked Files (${diagnostics?.documentCount ?: 0})", formatBytes(diagnostics?.documentBytes ?: 0L))
                                BreakdownLine("Recycle Bin (${diagnostics?.trashedCount ?: 0})", formatBytes(diagnostics?.trashBytes ?: 0L))
                                BreakdownLine("Total Encrypted Disk", formatBytes(diagnostics?.totalEncryptedBytes ?: 0L))
                            }
                        }
                        SettingActionRow(
                            title = "Rotate AES-256-GCM Key",
                            subtitle = "Key v${state.keyVersion} · re-encrypts all media blobs in this vault",
                            actionLabel = "Rotate",
                            tag = "btn_rotate_keys",
                            onClick = { viewModel.rotateKeys() }
                        )
                        SettingActionRow(
                            title = "Orphan Blob Cleanup",
                            subtitle = "${diagnostics?.orphanBlobCount ?: 0} unreferenced encrypted file(s)",
                            actionLabel = "Clean",
                            tag = "btn_cleanup_storage",
                            onClick = { viewModel.runCleanup() }
                        )
                        SettingActionRow(
                            title = "Security Audit Log",
                            subtitle = "${auditLogs.size} encrypted vault activity event(s)",
                            actionLabel = "View",
                            tag = "btn_view_audit_logs",
                            onClick = { showAuditDialog = true }
                        )
                    }
                }

                // 4. Appearance
                item {
                    SectionCard(title = "Appearance", icon = Icons.Default.Palette) {
                        Text("Theme Surface", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                                )
                            }
                        }
                        SectionDivider()
                        Text(
                            text = "Accent Color",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            AccentPreset.entries.forEach { accent ->
                                val selected = state.accentPreset == accent
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setAccentPreset(accent) },
                                    label = { Text(accent.label) },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(accent.color)
                                                .border(
                                                    width = if (selected) 1.5.dp else 0.dp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    shape = CircleShape
                                                )
                                        )
                                    },
                                    modifier = Modifier.testTag("accent_${accent.name.lowercase()}")
                                )
                            }
                        }
                        SectionDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Gallery Grid Columns", style = MaterialTheme.typography.titleSmall)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            listOf(2, 3, 4).forEach { cols ->
                                FilterChip(
                                    selected = state.gridColumns == cols,
                                    onClick = { viewModel.setGridColumns(cols) },
                                    label = { Text("$cols Columns") },
                                    modifier = Modifier.testTag("grid_cols_$cols")
                                )
                            }
                        }
                    }
                }

                // 5. Diagnostics & OS Compatibility
                item {
                    SectionCard(title = "Diagnostics & OS Compatibility", icon = Icons.Default.Info) {
                        val infoLines = listOf(
                            "App Version" to "v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                            "Package ID" to BuildConfig.APPLICATION_ID,
                            "OS / API" to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            "Media Access" to "Zero-permission Photo Picker & Scoped Storage",
                            "Cipher" to "Android Keystore AES-256-GCM (v${state.keyVersion})",
                            "Window Protection" to "FLAG_SECURE active + onPause cache zeroize",
                            "Vault Scope" to viewModel.mode.namespace
                        )
                        infoLines.forEach { (k, v) ->
                            BreakdownLine(k, v)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Note: On Android 10+ Scoped Storage prevents apps from silently deleting external gallery originals without user consent. OEM launchers refresh Activity Alias icons asynchronously.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (activePinDialog == PinDialogKind.PRIMARY) {
        PinEditorDialog(
            title = "Change Primary PIN",
            requireCurrentPin = state.requireCurrentPinToChange,
            onDismiss = { activePinDialog = null },
            onSave = { currentPin, newPin ->
                val err = viewModel.changePrimaryPin(currentPin, newPin)
                if (err == null) activePinDialog = null
                err
            }
        )
    } else if (activePinDialog == PinDialogKind.DECOY) {
        FakePasswordQuickDialog(
            hasExistingFakePin = state.hasDecoyPin,
            requireCurrentPin = state.requireCurrentPinToChange,
            onDismiss = { activePinDialog = null },
            onSave = { currentPin, newPin ->
                val err = viewModel.setOrChangeDecoyPin(currentPin, newPin)
                if (err == null) activePinDialog = null
                err
            },
            onDisable = {
                viewModel.disableDecoyPin()
                activePinDialog = null
            }
        )
    }

    if (showDisableCurrentPinWarning) {
        AlertDialog(
            onDismissRequest = { showDisableCurrentPinWarning = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
            title = { Text("Disable Current PIN Check?") },
            text = {
                Text("If you leave Settings unlocked, anyone holding your phone could replace your Primary or Decoy PIN without entering the current PIN.")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.setRequireCurrentPin(false)
                    showDisableCurrentPinWarning = false
                }) { Text("Disable Anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableCurrentPinWarning = false }) { Text("Keep ON") }
            }
        )
    }

    if (showPanicConfirm) {
        AlertDialog(
            onDismissRequest = { showPanicConfirm = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Shred All Items?") },
            text = { Text("This irreversibly overwrites and deletes all encrypted files, notes, and folders in this vault.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showPanicConfirm = false
                        viewModel.panicWipe(onPanicComplete)
                    }
                ) { Text("Shred Now") }
            },
            dismissButton = {
                TextButton(onClick = { showPanicConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAuditDialog) {
        val formatter = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
        AlertDialog(
            onDismissRequest = { showAuditDialog = false },
            icon = { Icon(Icons.Default.History, contentDescription = null) },
            title = { Text("Security Audit Logs") },
            text = {
                if (auditLogs.isEmpty()) {
                    Text("No events logged yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(auditLogs, key = { it.id }) { log ->
                            Column {
                                Text(
                                    text = "${log.eventType} · ${formatter.format(Date(log.timestampMs))}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(text = log.summary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAuditDialog = false }) { Text("Close") }
            }
        )
    }

    if (showIntruderDialog) {
        val formatter = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
        AlertDialog(
            onDismissRequest = { showIntruderDialog = false },
            icon = { Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Failed Access Attempts") },
            text = {
                if (intruderLogs.isEmpty()) {
                    Text("No failed unlock attempts recorded.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.height(240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(intruderLogs, key = { it.id }) { log ->
                            Column {
                                Text(
                                    text = "${log.source} · ${formatter.format(Date(log.timestampMs))}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(text = "Input: ${log.maskedAttempt}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (intruderLogs.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearIntruderLogs() }) {
                        Text("Clear Logs", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showIntruderDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun BreakdownLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun PinEditorDialog(
    title: String,
    requireCurrentPin: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> String?
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (requireCurrentPin) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it.filter(Char::isDigit).take(12); error = null },
                        label = { Text("Current Primary PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth().testTag("pin_editor_current")
                    )
                }
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { newPin = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("New PIN (4–12 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("pin_editor_new")
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("Confirm New PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("pin_editor_confirm")
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = if (newPin != confirmPin) "New PINs do not match"
                    else onSave(currentPin, newPin)
                },
                modifier = Modifier.testTag("pin_editor_save")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AliasIconGrid(
    aliases: List<LauncherAliasOption>,
    activeAlias: LauncherAliasOption,
    onSelect: (LauncherAliasOption) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = 3
    ) {
        aliases.forEach { alias ->
            val active = activeAlias == alias
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .then(
                        if (active) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(18.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(alias) }
                    .testTag("alias_option_${alias.name.lowercase()}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Image(
                        painter = painterResource(id = alias.previewResId),
                        contentDescription = "${alias.label} icon",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Text(
                        text = alias.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (active) "ACTIVE" else alias.subtitle,
                        fontFamily = if (active) JetBrainsMonoFamily else null,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        // Keep last row items balanced when a group has 5 items across 3 columns
        if (aliases.size % 3 == 2) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return if (bytes >= 1024L * 1024L) {
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    } else {
        "${(bytes / 1024L).coerceAtLeast(if (bytes > 0L) 1L else 0L)} KB"
    }
}

