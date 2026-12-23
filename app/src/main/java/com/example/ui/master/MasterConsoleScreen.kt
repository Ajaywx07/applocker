package com.example.ui.master

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ScheduleSend
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.core.data.local.CompanionMediaEntity
import com.example.core.data.local.PairedDeviceEntity
import com.example.core.data.local.VaultRepository
import com.example.core.data.remote.RelayState
import com.example.core.data.remote.VaultRelayClient
import com.example.core.security.SecurityPreferences
import com.example.core.security.SecuritySettingsState
import com.example.ui.theme.JetBrainsMonoFamily
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MasterConsoleRoute(
    vaultRepository: VaultRepository,
    securityPreferences: SecurityPreferences,
    vaultRelayClient: VaultRelayClient,
    onSuppressAutoFinish: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val consoleViewModel: MasterConsoleViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                MasterConsoleViewModel(
                    vaultRepository = vaultRepository,
                    securityPreferences = securityPreferences,
                    vaultRelayClient = vaultRelayClient
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var firebaseUser by remember { mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull()) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            firebaseUser = auth.currentUser
            if (auth.currentUser != null) {
                consoleViewModel.syncNowSilent()
            }
        }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose { runCatching { Firebase.auth.removeAuthStateListener(listener) } }
    }

    val devices by consoleViewModel.devices.collectAsStateWithLifecycle()
    val allCompanionMedia by consoleViewModel.allCompanionMedia.collectAsStateWithLifecycle()
    val selectedDeviceId by consoleViewModel.selectedDeviceId.collectAsStateWithLifecycle()
    val selectedDeviceMedia by consoleViewModel.selectedDeviceMedia.collectAsStateWithLifecycle()
    val activeTab by consoleViewModel.activeTab.collectAsStateWithLifecycle()
    val isGridView by consoleViewModel.isGridView.collectAsStateWithLifecycle()
    val lightboxItemId by consoleViewModel.lightboxItemId.collectAsStateWithLifecycle()
    val folderFilter by consoleViewModel.selectedFolderFilter.collectAsStateWithLifecycle()
    val deletionFilter by consoleViewModel.deletionFilter.collectAsStateWithLifecycle()
    val selectedGalleryIds by consoleViewModel.selectedGalleryIds.collectAsStateWithLifecycle()
    val onlineOnlyFilter by consoleViewModel.onlineOnlyFilter.collectAsStateWithLifecycle()
    val securityState by consoleViewModel.securityState.collectAsStateWithLifecycle()
    val relayState by consoleViewModel.relayState.collectAsStateWithLifecycle()
    val thumbVersion by consoleViewModel.thumbVersion.collectAsStateWithLifecycle()
    val originalPhotoStatus by consoleViewModel.originalPhotoStatus.collectAsStateWithLifecycle()

    val selectedDevice = remember(devices, selectedDeviceId) {
        devices.firstOrNull { it.deviceId == selectedDeviceId }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var showPairDialog by remember { mutableStateOf(false) }
    var deviceToRemove by remember { mutableStateOf<PairedDeviceEntity?>(null) }
    var showRelayUrlDialog by remember { mutableStateOf(false) }
    var moveTargetItem by remember { mutableStateOf<CompanionMediaEntity?>(null) }
    var showRemoteLockDialog by remember { mutableStateOf(false) }
    var showCloudSyncSheet by remember { mutableStateOf(false) }

    // Full-screen Lightbox when user taps any locked item in a device's gallery
    val activeLightboxId = lightboxItemId
    if (selectedDevice != null && activeLightboxId != null) {
        val visibleLockedItems = remember(selectedDeviceMedia, folderFilter, deletionFilter) {
            selectedDeviceMedia
                .filter { it.isLockedInVault }
                .filter { folderFilter == null || it.folderName == folderFilter }
                .filter {
                    when (deletionFilter) {
                        MasterDeletionFilter.ALL -> true
                        MasterDeletionFilter.ACTIVE_ONLY -> !it.deletedLocally
                        MasterDeletionFilter.DELETED_LOCALLY -> it.deletedLocally
                    }
                }
        }
        MasterLightboxScreen(
            device = selectedDevice,
            items = visibleLockedItems,
            initialItemId = activeLightboxId,
            thumbVersion = thumbVersion,
            originalPhotoStatus = originalPhotoStatus,
            loadLightboxBitmap = { consoleViewModel.loadLightboxBitmap(it) },
            getCachedLightboxBitmap = { consoleViewModel.getCachedLightboxBitmap(it) },
            onRequestOriginal = { consoleViewModel.requestOriginalPhoto(it) },
            onClose = { consoleViewModel.closeLightbox() },
            onUnlock = { consoleViewModel.remoteUnlockItem(selectedDevice, it) },
            onMove = { moveTargetItem = it },
            onDelete = { consoleViewModel.remoteDeleteItem(selectedDevice, it) }
        )
        return
    }

    BackHandler {
        if (selectedDevice != null) consoleViewModel.selectDevice(null)
        else onBack()
    }

    LaunchedEffect(Unit) {
        consoleViewModel.events.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedDevice != null) consoleViewModel.selectDevice(null) else onBack()
                        },
                        modifier = Modifier.testTag("master_console_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = selectedDevice?.deviceName ?: stringResource(R.string.master_console_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedDevice?.let { "Namespace: vault_remote/${it.deviceId}" }
                                ?: "${devices.size} linked device(s) · ${relayState.status.label}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (selectedDevice != null && activeTab == 0) {
                        IconButton(
                            onClick = { consoleViewModel.toggleGridView() },
                            modifier = Modifier.testTag("master_gallery_view_toggle")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                contentDescription = stringResource(R.string.cd_toggle_view)
                            )
                        }
                    }
                    IconButton(
                        onClick = { showCloudSyncSheet = true },
                        modifier = Modifier.testTag("master_cloud_sync_button")
                    ) {
                        Icon(
                            imageVector = if (firebaseUser != null) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                            contentDescription = "Optional cloud workspace sync",
                            tint = if (firebaseUser != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (selectedDevice == null) {
                        IconButton(
                            onClick = { showPairDialog = true },
                            modifier = Modifier.testTag("pair_device_icon_button")
                        ) {
                            Icon(Icons.Default.AddLink, contentDescription = "Pair new device")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (selectedDevice == null) {
                DeviceListDashboard(
                    devices = devices,
                    allMedia = allCompanionMedia,
                    securityState = securityState,
                    relayState = relayState,
                    onlineOnlyFilter = onlineOnlyFilter,
                    onToggleOnlineOnly = { consoleViewModel.setOnlineOnlyFilter(it) },
                    onPurgeOfflinePeers = { consoleViewModel.purgeOfflineStaleDevices() },
                    onRemoveDevice = { deviceToRemove = it },
                    onPairDevice = { showPairDialog = true },
                    onSelectDevice = { consoleViewModel.selectDevice(it.deviceId) },
                    onToggleConsent = { device, granted -> consoleViewModel.toggleConsent(device, granted) },
                    onToggleMasterExclusion = { consoleViewModel.setMasterExclusionRetainRemote(it) },
                    onToggleAutoSync = { consoleViewModel.setAutoSyncOnLockEnabled(it) },
                    onOpenRelayConfig = { showRelayUrlDialog = true },
                    onRetryQueueNow = { consoleViewModel.flushRetryQueueManually() },
                    onRotateAllKeys = {
                        devices.forEach { consoleViewModel.rotateDeviceKey(it) }
                    },
                    onLockConsole = onBack
                )
            } else {
                SelectedDeviceConsole(
                    device = selectedDevice,
                    media = selectedDeviceMedia,
                    activeTab = activeTab,
                    isGridView = isGridView,
                    folderFilter = folderFilter,
                    deletionFilter = deletionFilter,
                    selectedGalleryIds = selectedGalleryIds,
                    relayState = relayState,
                    thumbVersion = thumbVersion,
                    resolveThumbBitmap = { item ->
                        consoleViewModel.loadThumbnail(item)
                        consoleViewModel.getCachedThumbnail(item)
                    },
                    onOpenLightbox = { item -> consoleViewModel.openLightbox(item.id) },
                    onSelectTab = { consoleViewModel.selectTab(it) },
                    onSelectFolder = { consoleViewModel.selectFolderFilter(it) },
                    onSelectDeletionFilter = { consoleViewModel.setDeletionFilter(it) },
                    onToggleConsent = { granted -> consoleViewModel.toggleConsent(selectedDevice, granted) },
                    onRotateKey = { consoleViewModel.rotateDeviceKey(selectedDevice) },
                    onRelayFetchMetadata = { consoleViewModel.fetchMetadataViaRelay(selectedDevice) },
                    onToggleGallerySelection = { consoleViewModel.toggleGallerySelection(it) },
                    onOpenLockSelected = { showRemoteLockDialog = true },
                    onUnlockItem = { item -> consoleViewModel.remoteUnlockItem(selectedDevice, item) },
                    onMoveItem = { item -> moveTargetItem = item },
                    onDeleteItem = { item -> consoleViewModel.remoteDeleteItem(selectedDevice, item) }
                )
            }
        }
    }

    if (showPairDialog) {
        PairDeviceDialog(
            onDismiss = { showPairDialog = false },
            onPair = { name, model, onDone ->
                consoleViewModel.pairNewDevice(name, model) { err ->
                    if (err == null) showPairDialog = false
                    onDone(err)
                }
            }
        )
    }

    val pendingRemove = deviceToRemove
    if (pendingRemove != null) {
        AlertDialog(
            onDismissRequest = { deviceToRemove = null },
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Remove Paired Device?") },
            text = {
                Text(
                    "Remove '${pendingRemove.deviceName}' and its cached thumbnails from this console and the relay room?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    consoleViewModel.removeDevice(pendingRemove)
                    deviceToRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deviceToRemove = null }) { Text("Cancel") }
            }
        )
    }

    if (showRelayUrlDialog) {
        var urlInput by remember { mutableStateOf(securityState.relayServerUrl) }
        var roomKeyInput by remember { mutableStateOf(securityState.relayRoomKey) }
        AlertDialog(
            onDismissRequest = { showRelayUrlDialog = false },
            icon = { Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("WebSocket Relay Endpoint") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your deployed relay-server wss:// URL and matching Room Secret Key on all linked phones. Raw video streaming remains disabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it.take(180) },
                        label = { Text("Relay WebSocket URL (wss://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("relay_url_input")
                    )
                    OutlinedTextField(
                        value = roomKeyInput,
                        onValueChange = { roomKeyInput = it.take(96) },
                        label = { Text("Vault Room Secret Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("relay_room_key_input")
                    )
                    TextButton(
                        onClick = {
                            urlInput = SecurityPreferences.DEFAULT_RELAY_WS_URL
                            roomKeyInput = SecurityPreferences.DEFAULT_RELAY_ROOM_KEY
                        }
                    ) {
                        Text("Reset to rubivault.onrender.com")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        consoleViewModel.connectRelay(urlInput, roomKeyInput)
                        showRelayUrlDialog = false
                    },
                    modifier = Modifier.testTag("save_relay_url_button")
                ) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = { showRelayUrlDialog = false }) { Text("Cancel") }
            }
        )
    }

    val pendingMove = moveTargetItem
    if (pendingMove != null && selectedDevice != null) {
        val folders = remember(selectedDeviceMedia) {
            (listOf("Camera", "Documents", "Private") + selectedDeviceMedia.map { it.folderName }).distinct()
        }
        AlertDialog(
            onDismissRequest = { moveTargetItem = null },
            title = { Text("Move Inside Device Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    folders.forEach { folder ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    consoleViewModel.remoteMoveItem(selectedDevice, pendingMove, folder)
                                    moveTargetItem = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(folder, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveTargetItem = null }) { Text("Cancel") }
            }
        )
    }

    if (showRemoteLockDialog && selectedDevice != null) {
        val chosenItems = selectedDeviceMedia.filter { it.id in selectedGalleryIds && !it.isLockedInVault }
        var targetFolder by remember { mutableStateOf("Private") }
        var customFolder by remember { mutableStateOf("") }
        var hideFromGallery by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showRemoteLockDialog = false },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Remote Lock to Device Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Locks ${chosenItems.size} selected item(s) exclusively into vault_remote/${selectedDevice.deviceId}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Camera", "Documents", "Private").forEach { folder ->
                            FilterChip(
                                selected = targetFolder == folder && customFolder.isBlank(),
                                onClick = {
                                    targetFolder = folder
                                    customFolder = ""
                                },
                                label = { Text(folder) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customFolder,
                        onValueChange = { customFolder = it.take(30) },
                        label = { Text("Or custom folder name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Hide from target device gallery", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Removes public gallery copy after encryption",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = hideFromGallery, onCheckedChange = { hideFromGallery = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val destFolder = customFolder.trim().ifBlank { targetFolder }
                    showRemoteLockDialog = false
                    consoleViewModel.remoteLockItems(
                        device = selectedDevice,
                        items = chosenItems,
                        targetFolder = destFolder,
                        hideFromGallery = hideFromGallery
                    )
                }) { Text("Encrypt & Lock") }
            },
            dismissButton = {
                TextButton(onClick = { showRemoteLockDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCloudSyncSheet) {
        var isSigningIn by remember { mutableStateOf(false) }
        var authMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showCloudSyncSheet = false },
            icon = { Icon(Icons.Default.CloudQueue, contentDescription = null) },
            title = { Text("Cloud Multi-Device Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (firebaseUser != null) {
                            "Signed in as ${firebaseUser?.email ?: "Google account"}. Master Console automatically syncs linked devices and thumbnails on every app open."
                        } else {
                            "Sign in with the same Google account on linked devices (or configure a live wss:// relay endpoint) to automatically sync Master Vault data across phones."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (authMsg != null) {
                        Text(authMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                if (firebaseUser == null) {
                    Button(
                        enabled = !isSigningIn,
                        onClick = {
                            isSigningIn = true
                            authMsg = null
                            onSuppressAutoFinish(true)
                            launchOptionalGoogleSignIn(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onComplete = { user, err ->
                                    onSuppressAutoFinish(false)
                                    isSigningIn = false
                                    if (user != null) {
                                        firebaseUser = user
                                        consoleViewModel.syncNowSilent()
                                        showCloudSyncSheet = false
                                    } else if (err != null) {
                                        authMsg = err
                                    }
                                }
                            )
                        }
                    ) { Text(if (isSigningIn) "Connecting..." else stringResource(R.string.sign_in_google)) }
                } else {
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(NonCancellable) {
                                runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
                                runCatching { Firebase.auth.signOut() }
                            }
                            firebaseUser = null
                            showCloudSyncSheet = false
                        }
                    }) { Text("Sign Out") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloudSyncSheet = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun DeviceListDashboard(
    devices: List<PairedDeviceEntity>,
    allMedia: List<CompanionMediaEntity>,
    securityState: SecuritySettingsState,
    relayState: RelayState,
    onlineOnlyFilter: Boolean,
    onToggleOnlineOnly: (Boolean) -> Unit,
    onPurgeOfflinePeers: () -> Unit,
    onRemoveDevice: (PairedDeviceEntity) -> Unit,
    onPairDevice: () -> Unit,
    onSelectDevice: (PairedDeviceEntity) -> Unit,
    onToggleConsent: (PairedDeviceEntity, Boolean) -> Unit,
    onToggleMasterExclusion: (Boolean) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onOpenRelayConfig: () -> Unit,
    onRetryQueueNow: () -> Unit,
    onRotateAllKeys: () -> Unit,
    onLockConsole: () -> Unit
) {
    val localDeviceId = securityState.deviceId
    val sortedDevices = remember(devices, localDeviceId, onlineOnlyFilter) {
        devices
            .filter { !onlineOnlyFilter || it.isOnline || it.deviceId == localDeviceId }
            .sortedWith(
                compareByDescending<PairedDeviceEntity> { it.deviceId == localDeviceId }
                    .thenByDescending { it.isOnline }
                    .thenByDescending { it.lastSyncMs }
            )
    }
    val liveOnlineCount = remember(devices) { devices.count { it.isOnline } }
    val offlineRemoteCount = remember(devices, localDeviceId) {
        devices.count { it.deviceId != localDeviceId && !it.isOnline }
    }
    val totalLocked = allMedia.count { it.isLockedInVault }
    val deletedLocallyCount = allMedia.count { it.deletedLocally }
    val totalRetryQueue = allMedia.count { it.syncState == "RETRY_QUEUED" || it.syncState == "DELETE_RETRY_QUEUED" }
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().testTag("global_fleet_overview_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Global Fleet Overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = relayState.status.label,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatBadge("Devices", "${devices.size}", modifier = Modifier.weight(1f))
                        StatBadge("Master", "$totalLocked", modifier = Modifier.weight(1f))
                        StatBadge(
                            "Retry Queue",
                            "$totalRetryQueue",
                            highlightWarning = totalRetryQueue > 0,
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            "Del. Locally",
                            "$deletedLocallyCount",
                            highlightWarning = deletedLocallyCount > 0,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (totalRetryQueue > 0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.ScheduleSend, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "$totalRetryQueue item(s) in offline retry queue · auto-flushes on reconnect",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                TextButton(onClick = onRetryQueueNow, modifier = Modifier.testTag("fleet_retry_now_button")) {
                                    Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onPairDevice,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pair_device_button")
                        ) {
                            Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pair Device")
                        }
                        OutlinedButton(
                            onClick = onRotateAllKeys,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("master_rotate_all_button")
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Rotate Keys")
                        }
                    }
                    OutlinedButton(
                        onClick = onLockConsole,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("master_lock_exit_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lock & Return to Calculator")
                    }
                }
            }
        }

        // Master Exclusion Flag, Immediate Auto-Sync & WebSocket Auto-Reconnect Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Text("Master Retention & Real-Time Relay", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Master Exclusion Flag (No Cascade Delete)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Local deletions mark 'Deleted Locally' while keeping encrypted Master copies permanently available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = securityState.masterExclusionRetainRemote,
                            onCheckedChange = onToggleMasterExclusion,
                            modifier = Modifier.testTag("master_exclusion_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Immediate Lock Auto-Sync", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Copies & encrypts photos to Master Vault the instant they are locked, with WorkManager retry queue.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = securityState.autoSyncOnLockEnabled,
                            onCheckedChange = onToggleAutoSync,
                            modifier = Modifier.testTag("master_autosync_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("WebSocket Auto-Reconnect Relay", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "${securityState.relayServerUrl} · Room: ${securityState.relayRoomKey}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Use a unique Room Secret Key in Relay URL so only your own devices connect here.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = relayState.lastCommandSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenRelayConfig,
                            modifier = Modifier.testTag("configure_relay_button")
                        ) {
                            Text("Relay URL")
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Paired Fleet Devices ($liveOnlineCount live / ${devices.size} total)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (offlineRemoteCount > 0) {
                        TextButton(
                            onClick = onPurgeOfflinePeers,
                            modifier = Modifier.testTag("purge_offline_peers_button")
                        ) {
                            Text("Clean Offline ($offlineRemoteCount)")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !onlineOnlyFilter,
                        onClick = { onToggleOnlineOnly(false) },
                        label = { Text("All (${devices.size})") }
                    )
                    FilterChip(
                        selected = onlineOnlyFilter,
                        onClick = { onToggleOnlineOnly(true) },
                        label = { Text("Live Only ($liveOnlineCount)") }
                    )
                }
            }
        }

        items(sortedDevices, key = { it.deviceId }) { device ->
            val deviceMedia = allMedia.filter { it.deviceId == device.deviceId }
            val deviceLockedCount = deviceMedia.count { it.isLockedInVault }
            val deviceDeletedLocally = deviceMedia.count { it.deletedLocally }
            val deviceRetryCount = maxOf(
                device.pendingRetryCount,
                deviceMedia.count { it.syncState == "RETRY_QUEUED" || it.syncState == "DELETE_RETRY_QUEUED" }
            )
            val isLocalDevice = device.deviceId == localDeviceId
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectDevice(device) }
                    .testTag("paired_device_card_${device.deviceId}")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Devices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(device.deviceName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                !device.isOnline -> MaterialTheme.colorScheme.error
                                                deviceRetryCount > 0 -> Color(0xFFF59E0B)
                                                else -> MaterialTheme.colorScheme.tertiary
                                            }
                                        )
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (device.isOnline) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = if (device.isOnline) device.connectionStatus else "OFFLINE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (device.isOnline) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = device.modelName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$deviceLockedCount items · Synced ${formatter.format(Date(device.lastSyncMs))}" +
                                    if (deviceDeletedLocally > 0) " · $deviceDeletedLocally deleted locally" else "",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (deviceRetryCount > 0) {
                                    "Offline Retry Queue: $deviceRetryCount pending"
                                } else {
                                    "Retry Queue: 0 pending · Key v${device.keyVersion}"
                                },
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (deviceRetryCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("device_retry_queue_${device.deviceId}")
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isLocalDevice) {
                            IconButton(
                                onClick = { onRemoveDevice(device) },
                                modifier = Modifier.testTag("remove_device_${device.deviceId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Remove ${device.deviceName}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Switch(
                            checked = device.consentGranted,
                            onCheckedChange = { onToggleConsent(device, it) },
                            modifier = Modifier.testTag("device_consent_switch_${device.deviceId}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBadge(
    label: String,
    value: String,
    highlightWarning: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlightWarning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (highlightWarning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlightWarning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectedDeviceConsole(
    device: PairedDeviceEntity,
    media: List<CompanionMediaEntity>,
    activeTab: Int,
    isGridView: Boolean,
    folderFilter: String?,
    deletionFilter: MasterDeletionFilter,
    selectedGalleryIds: Set<Long>,
    relayState: RelayState,
    thumbVersion: Int,
    resolveThumbBitmap: (CompanionMediaEntity) -> Bitmap?,
    onOpenLightbox: (CompanionMediaEntity) -> Unit,
    onSelectTab: (Int) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onSelectDeletionFilter: (MasterDeletionFilter) -> Unit,
    onToggleConsent: (Boolean) -> Unit,
    onRotateKey: () -> Unit,
    onRelayFetchMetadata: () -> Unit,
    onToggleGallerySelection: (Long) -> Unit,
    onOpenLockSelected: () -> Unit,
    onUnlockItem: (CompanionMediaEntity) -> Unit,
    onMoveItem: (CompanionMediaEntity) -> Unit,
    onDeleteItem: (CompanionMediaEntity) -> Unit
) {
    val lockedItems = remember(media) { media.filter { it.isLockedInVault } }
    val galleryItems = remember(media) { media.filter { !it.isLockedInVault && !it.isHiddenFromGallery } }
    val deletedLocallyCount = remember(lockedItems) { lockedItems.count { it.deletedLocally } }
    val activeDeviceCount = remember(lockedItems) { lockedItems.count { !it.deletedLocally } }
    val folderNames = remember(lockedItems) {
        (listOf("Camera", "Documents", "Private") + lockedItems.map { it.folderName }).distinct()
    }
    val visibleVaultItems = remember(lockedItems, folderFilter, deletionFilter) {
        lockedItems
            .filter { folderFilter == null || it.folderName == folderFilter }
            .filter {
                when (deletionFilter) {
                    MasterDeletionFilter.ALL -> true
                    MasterDeletionFilter.ACTIVE_ONLY -> !it.deletedLocally
                    MasterDeletionFilter.DELETED_LOCALLY -> it.deletedLocally
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
    ) {
        // Isolated Device + WebSocket Relay Header Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Column {
                            Text("Isolated Master Gallery · Tap to Zoom", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Key v${device.keyVersion} · ${lockedItems.size} master copies · $deletedLocallyCount deleted locally",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(onClick = onRotateKey) {
                        Text("Rotate Key")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Relay: ${relayState.status.label}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = relayState.lastCommandSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onRelayFetchMetadata,
                        modifier = Modifier.testTag("relay_fetch_metadata_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Now")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Opt-in target gallery access consent", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = device.consentGranted, onCheckedChange = onToggleConsent)
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { onSelectTab(0) },
                text = { Text("Master Gallery (${lockedItems.size})") },
                modifier = Modifier.testTag("tab_device_vault")
            )
            Tab(
                selected = activeTab == 1,
                onClick = { onSelectTab(1) },
                text = { Text("Target Gallery (${galleryItems.size})") },
                modifier = Modifier.testTag("tab_target_gallery")
            )
        }

        if (activeTab == 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = folderFilter == null,
                        onClick = { onSelectFolder(null) },
                        label = { Text("All Folders (${lockedItems.size})") }
                    )
                }
                items(folderNames) { folder ->
                    val count = lockedItems.count { it.folderName == folder }
                    FilterChip(
                        selected = folderFilter == folder,
                        onClick = { onSelectFolder(folder) },
                        label = { Text("$folder ($count)") }
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = deletionFilter == MasterDeletionFilter.ALL,
                        onClick = { onSelectDeletionFilter(MasterDeletionFilter.ALL) },
                        label = { Text("All Status") },
                        modifier = Modifier.testTag("filter_all_status_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = deletionFilter == MasterDeletionFilter.ACTIVE_ONLY,
                        onClick = { onSelectDeletionFilter(MasterDeletionFilter.ACTIVE_ONLY) },
                        label = { Text("On Device ($activeDeviceCount)") },
                        modifier = Modifier.testTag("filter_active_status_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = deletionFilter == MasterDeletionFilter.DELETED_LOCALLY,
                        onClick = { onSelectDeletionFilter(MasterDeletionFilter.DELETED_LOCALLY) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Deleted Locally ($deletedLocallyCount)") },
                        modifier = Modifier.testTag("filter_deleted_locally_chip")
                    )
                }
            }

            if (visibleVaultItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (deletionFilter == MasterDeletionFilter.DELETED_LOCALLY) {
                            "No source-deleted items in this folder. Items deleted on the phone with Master Exclusion active will appear here with a 'Deleted Locally' badge."
                        } else {
                            "No encrypted master copies in this filter yet. Lock a photo on any linked device to see it appear immediately."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize().testTag("master_device_lazy_grid")
                ) {
                    items(visibleVaultItems, key = { it.id }, contentType = { "master_grid_thumb" }) { item ->
                        val bitmap = remember(item.id, item.thumbnailPreviewPath, thumbVersion) {
                            resolveThumbBitmap(item)
                        }
                        CompanionVaultGridTile(
                            item = item,
                            thumbnailBitmap = bitmap,
                            onClick = { onOpenLightbox(item) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize().testTag("master_device_lazy_list")
                ) {
                    items(visibleVaultItems, key = { it.id }, contentType = { "master_list_item" }) { item ->
                        val bitmap = remember(item.id, item.thumbnailPreviewPath, thumbVersion) {
                            resolveThumbBitmap(item)
                        }
                        CompanionVaultItemCard(
                            item = item,
                            thumbnailBitmap = bitmap,
                            onOpenLightbox = { onOpenLightbox(item) },
                            onUnlock = { onUnlockItem(item) },
                            onMove = { onMoveItem(item) },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
            }
        } else {
            if (!device.consentGranted) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(44.dp))
                        Text("Opt-In Consent Disabled", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Enable explicit user consent on ${device.deviceName} above before requesting gallery thumbnails or remote locking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { onToggleConsent(true) }) { Text("Grant Device Consent") }
                    }
                }
            } else if (galleryItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "All synced thumbnails from ${device.deviceName} are already encrypted inside its isolated vault.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (selectedGalleryIds.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${selectedGalleryIds.size} selected", style = MaterialTheme.typography.labelLarge)
                                Button(
                                    onClick = onOpenLockSelected,
                                    modifier = Modifier.testTag("remote_lock_selected_button")
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Lock Into Device")
                                }
                            }
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(galleryItems, key = { it.id }) { item ->
                            val selected = item.id in selectedGalleryIds
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                                        else Modifier
                                    )
                                    .clickable { onToggleGallerySelection(item.id) }
                                    .testTag("target_gallery_item_${item.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (item.isVideo) Icons.Default.VideocamOff else Icons.Default.Photo,
                                            contentDescription = item.title,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "Public Gallery · ${item.folderName} · ${item.sizeBytes / 1024} KB",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = if (selected) "Selected" else "Select item",
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionVaultGridTile(
    item: CompanionMediaEntity,
    thumbnailBitmap: Bitmap?,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (item.deletedLocally) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(14.dp))
                } else Modifier
            )
            .clickable(onClick = onClick)
            .testTag("master_vault_grid_item_${item.id}")
    ) {
        if (thumbnailBitmap != null) {
            Image(
                bitmap = thumbnailBitmap.asImageBitmap(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isVideo) Icons.Default.VideocamOff else Icons.Default.Photo,
                    contentDescription = item.title,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        if (item.deletedLocally) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = "Del. Locally",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        } else if (item.syncState == "RETRY_QUEUED" || item.syncState == "DELETE_RETRY_QUEUED") {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = "Queued",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        if (item.isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                    .padding(4.dp)
            ) {
                Icon(Icons.Default.VideocamOff, contentDescription = "Video thumbnail only", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.56f))
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompanionVaultItemCard(
    item: CompanionMediaEntity,
    thumbnailBitmap: Bitmap?,
    onOpenLightbox: () -> Unit,
    onUnlock: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (item.deletedLocally) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                } else Modifier
            )
            .clickable(onClick = onOpenLightbox)
            .testTag("master_vault_item_${item.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap.asImageBitmap(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (item.isVideo) Icons.Default.VideocamOff else Icons.Default.Photo,
                            contentDescription = item.title,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${item.folderName} · ${(item.sizeBytes / 1024L).coerceAtLeast(1)} KB · AES-256-GCM",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item.deletedLocally) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.testTag("deleted_locally_badge_${item.id}")
                            ) {
                                Text(
                                    text = "Deleted Locally",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else if (item.syncState == "RETRY_QUEUED" || item.syncState == "DELETE_RETRY_QUEUED") {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = "Retry Queued (${item.retryCount})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "Auto-Synced",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.isVideo) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "VIDEO · THUMB ONLY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = onUnlock) {
                    Icon(Icons.Default.LockOpen, contentDescription = "Unlock back to gallery", tint = MaterialTheme.colorScheme.tertiary)
                }
                IconButton(onClick = onMove) {
                    Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move folder")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Shred from Master Vault", tint = MaterialTheme.colorScheme.error)
                }
            }
            if (item.deletedLocally) {
                Text(
                    text = "Removed from source device; encrypted Master backup copy preserved permanently.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun PairDeviceDialog(
    onDismiss: () -> Unit,
    onPair: (String, String, (String?) -> Unit) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AddLink, contentDescription = null) },
        title = { Text("Pair Companion Device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(50); error = null },
                    label = { Text("Device nickname (e.g. Pixel Tablet)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pair_device_name_input")
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it.take(60) },
                    label = { Text("Model / OS (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPair(name, model) { error = it } },
                modifier = Modifier.testTag("confirm_pair_device_button")
            ) { Text("Pair") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun launchOptionalGoogleSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onComplete: (com.google.firebase.auth.FirebaseUser?, String?) -> Unit
) {
    val activity = context.findActivity() ?: run {
        onComplete(null, "Unable to launch Google Sign-In without an Activity")
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId.isBlank()) {
        onComplete(null, "Google Sign-In requires google-services.json with a Web OAuth client ID")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onComplete(Firebase.auth.currentUser, null)
            } else {
                onComplete(null, "Unexpected credential type")
            }
        } catch (_: GetCredentialCancellationException) {
            onComplete(null, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("MasterAuth", "Google Sign-In error", e)
            onComplete(null, e.localizedMessage ?: "Sign-in unavailable")
        }
    }
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    return if (resId != 0) context.getString(resId).trim() else ""
}
