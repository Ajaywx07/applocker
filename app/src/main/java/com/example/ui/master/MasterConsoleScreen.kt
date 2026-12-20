package com.example.ui.master

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
    onSuppressAutoFinish: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val consoleViewModel: MasterConsoleViewModel = viewModel(
        factory = viewModelFactory {
            initializer { MasterConsoleViewModel(vaultRepository) }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var firebaseUser by remember { mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull()) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> firebaseUser = auth.currentUser }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose { runCatching { Firebase.auth.removeAuthStateListener(listener) } }
    }

    val devices by consoleViewModel.devices.collectAsStateWithLifecycle()
    val allCompanionMedia by consoleViewModel.allCompanionMedia.collectAsStateWithLifecycle()
    val selectedDeviceId by consoleViewModel.selectedDeviceId.collectAsStateWithLifecycle()
    val selectedDeviceMedia by consoleViewModel.selectedDeviceMedia.collectAsStateWithLifecycle()
    val activeTab by consoleViewModel.activeTab.collectAsStateWithLifecycle()
    val folderFilter by consoleViewModel.selectedFolderFilter.collectAsStateWithLifecycle()
    val selectedGalleryIds by consoleViewModel.selectedGalleryIds.collectAsStateWithLifecycle()

    val selectedDevice = remember(devices, selectedDeviceId) {
        devices.firstOrNull { it.deviceId == selectedDeviceId }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var showPairDialog by remember { mutableStateOf(false) }
    var moveTargetItem by remember { mutableStateOf<CompanionMediaEntity?>(null) }
    var showRemoteLockDialog by remember { mutableStateOf(false) }
    var showCloudSyncSheet by remember { mutableStateOf(false) }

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
                                ?: "${devices.size} linked device(s) · Isolated namespaces",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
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
                    onPairDevice = { showPairDialog = true },
                    onSelectDevice = { consoleViewModel.selectDevice(it.deviceId) },
                    onToggleConsent = { device, granted -> consoleViewModel.toggleConsent(device, granted) },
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
                    folderFilter = folderFilter,
                    selectedGalleryIds = selectedGalleryIds,
                    onSelectTab = { consoleViewModel.selectTab(it) },
                    onSelectFolder = { consoleViewModel.selectFolderFilter(it) },
                    onToggleConsent = { granted -> consoleViewModel.toggleConsent(selectedDevice, granted) },
                    onRotateKey = { consoleViewModel.rotateDeviceKey(selectedDevice) },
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
            title = { Text("Optional Cloud Account Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (firebaseUser != null) {
                            "Signed in as ${firebaseUser?.email ?: "Google account"}. Local isolated device vaults remain primary and available offline."
                        } else {
                            "Multi-device vault registry runs locally with strict per-device namespace isolation. Optionally link a Google account when cloud sync is provisioned."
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
    onPairDevice: () -> Unit,
    onSelectDevice: (PairedDeviceEntity) -> Unit,
    onToggleConsent: (PairedDeviceEntity, Boolean) -> Unit,
    onRotateAllKeys: () -> Unit,
    onLockConsole: () -> Unit
) {
    val totalLocked = allMedia.count { it.isLockedInVault }
    val onlineCount = devices.count { it.isOnline }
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Global Fleet Overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatBadge("Paired Devices", "${devices.size}")
                        StatBadge("Online", "$onlineCount")
                        StatBadge("Locked Items", "$totalLocked")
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

        item {
            Text(
                text = "Paired Devices (${devices.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(devices, key = { it.deviceId }) { device ->
            val deviceLockedCount = allMedia.count { it.deviceId == device.deviceId && it.isLockedInVault }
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
                        Column {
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
                                            if (device.isOnline) MaterialTheme.colorScheme.tertiary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                )
                            }
                            Text(
                                text = device.modelName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$deviceLockedCount locked · Key v${device.keyVersion} · Synced ${formatter.format(Date(device.lastSyncMs))}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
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

@Composable
private fun StatBadge(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectedDeviceConsole(
    device: PairedDeviceEntity,
    media: List<CompanionMediaEntity>,
    activeTab: Int,
    folderFilter: String?,
    selectedGalleryIds: Set<Long>,
    onSelectTab: (Int) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onToggleConsent: (Boolean) -> Unit,
    onRotateKey: () -> Unit,
    onToggleGallerySelection: (Long) -> Unit,
    onOpenLockSelected: () -> Unit,
    onUnlockItem: (CompanionMediaEntity) -> Unit,
    onMoveItem: (CompanionMediaEntity) -> Unit,
    onDeleteItem: (CompanionMediaEntity) -> Unit
) {
    val lockedItems = remember(media) { media.filter { it.isLockedInVault } }
    val galleryItems = remember(media) { media.filter { !it.isLockedInVault && !it.isHiddenFromGallery } }
    val folderNames = remember(lockedItems) {
        (listOf("Camera", "Documents", "Private") + lockedItems.map { it.folderName }).distinct()
    }
    val visibleVaultItems = remember(lockedItems, folderFilter) {
        if (folderFilter == null) lockedItems else lockedItems.filter { it.folderName == folderFilter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
    ) {
        // Isolated Device Header Card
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Column {
                            Text("Strict Per-Device Namespace", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Key v${device.keyVersion} · ${lockedItems.size} encrypted · ${galleryItems.size} gallery",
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
                    Text("Opt-in target gallery access consent", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = device.consentGranted, onCheckedChange = onToggleConsent)
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { onSelectTab(0) },
                text = { Text("Device Vault (${lockedItems.size})") },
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
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = folderFilter == null,
                        onClick = { onSelectFolder(null) },
                        label = { Text("All (${lockedItems.size})") }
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

            if (visibleVaultItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No encrypted files in this device folder yet. Switch to 'Target Gallery' to remotely lock items into ${device.deviceName}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleVaultItems, key = { it.id }) { item ->
                        CompanionVaultItemCard(
                            item = item,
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
                                    Image(
                                        painter = painterResource(
                                            id = if (item.sampleResKey == "coffee") R.drawable.img_decoy_coffee_1797768369646
                                            else R.drawable.img_decoy_alpine_1797768370009
                                        ),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                                    )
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
private fun CompanionVaultItemCard(
    item: CompanionMediaEntity,
    onUnlock: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(
                    id = if (item.sampleResKey == "coffee") R.drawable.img_decoy_coffee_1797768369646
                    else R.drawable.img_decoy_alpine_1797768370009
                ),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${item.folderName} · AES-256-GCM" + if (item.isHiddenFromGallery) " · Hidden from gallery" else "",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onUnlock) {
                Icon(Icons.Default.LockOpen, contentDescription = "Unlock back to gallery", tint = MaterialTheme.colorScheme.tertiary)
            }
            IconButton(onClick = onMove) {
                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move folder")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = MaterialTheme.colorScheme.error)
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
    val clientId = try {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else "1008623511177-d9ccgafh924n79a0gthnjma0b06se3jk.apps.googleusercontent.com"
    } catch (_: Exception) {
        "1008623511177-d9ccgafh924n79a0gthnjma0b06se3jk.apps.googleusercontent.com"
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
