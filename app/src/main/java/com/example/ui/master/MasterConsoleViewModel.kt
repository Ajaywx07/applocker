package com.example.ui.master

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.local.CompanionMediaEntity
import com.example.core.data.local.PairedDeviceEntity
import com.example.core.data.local.VaultRepository
import com.example.core.data.remote.RelayState
import com.example.core.data.remote.RelaySyncSignal
import com.example.core.data.remote.VaultRelayClient
import com.example.core.security.SecureActivityGuard
import com.example.core.security.SecurityPreferences
import com.example.core.security.SecuritySettingsState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import java.io.File

enum class MasterDeletionFilter(val label: String) {
    ALL("All Items"),
    ACTIVE_ONLY("On Device"),
    DELETED_LOCALLY("Deleted Locally")
}

class MasterConsoleViewModel(
    private val vaultRepository: VaultRepository,
    private val securityPreferences: SecurityPreferences,
    private val vaultRelayClient: VaultRelayClient
) : ViewModel() {

    private val _selectedDeviceId = MutableStateFlow<String?>(null)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId.asStateFlow()

    private val _activeTab = MutableStateFlow(0) // 0 = Device Vault Gallery, 1 = Target Device Gallery (Opt-In)
    val activeTab: StateFlow<Int> = _activeTab.asStateFlow()

    private val _isGridView = MutableStateFlow(true)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _lightboxItemId = MutableStateFlow<Long?>(null)
    val lightboxItemId: StateFlow<Long?> = _lightboxItemId.asStateFlow()

    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    val selectedFolderFilter: StateFlow<String?> = _selectedFolderFilter.asStateFlow()

    private val _deletionFilter = MutableStateFlow(MasterDeletionFilter.ALL)
    val deletionFilter: StateFlow<MasterDeletionFilter> = _deletionFilter.asStateFlow()

    private val _selectedGalleryIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedGalleryIds: StateFlow<Set<Long>> = _selectedGalleryIds.asStateFlow()

    private val _onlineOnlyFilter = MutableStateFlow(false)
    val onlineOnlyFilter: StateFlow<Boolean> = _onlineOnlyFilter.asStateFlow()

    private val thumbCache = mutableMapOf<String, Bitmap>()
    private val lightboxCache = mutableMapOf<String, Bitmap>()
    private val _thumbVersion = MutableStateFlow(0)
    val thumbVersion: StateFlow<Int> = _thumbVersion.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    val securityState: StateFlow<SecuritySettingsState> = securityPreferences.state
    val relayState: StateFlow<RelayState> = vaultRelayClient.relayState
    val originalPhotoStatus: StateFlow<Map<String, String>> = vaultRepository.originalPhotoStatus

    val devices: StateFlow<List<PairedDeviceEntity>> = vaultRepository.observePairedDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allCompanionMedia: StateFlow<List<CompanionMediaEntity>> = vaultRepository.observeAllCompanionMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedDeviceMedia: StateFlow<List<CompanionMediaEntity>> = _selectedDeviceId
        .flatMapLatest { deviceId ->
            if (deviceId == null) flowOf(emptyList())
            else vaultRepository.observeCompanionMediaForDevice(deviceId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        // Automatically fetch & flush retry queue on Master Console open — zero manual action needed.
        // IncomingRemoteUpdate frames are handled globally once by AppContainer.startRealTimeSync().
        viewModelScope.launch {
            vaultRepository.syncAllLinkedDevicesNow()
        }
    }

    fun syncNowSilent() {
        viewModelScope.launch {
            vaultRepository.syncAllLinkedDevicesNow()
        }
    }

    fun flushRetryQueueManually() {
        viewModelScope.launch {
            val res = vaultRepository.flushOfflineRetryQueue()
            res.fold(
                onSuccess = { count ->
                    _events.emit(
                        if (count > 0) "Flushed $count queued item(s) to Master Vault"
                        else "Checked offline retry queue"
                    )
                },
                onFailure = { err ->
                    _events.emit(err.message ?: "Retry queue still waiting for connection")
                }
            )
        }
    }

    fun selectDevice(deviceId: String?) {
        _selectedDeviceId.value = deviceId
        _activeTab.value = 0
        _lightboxItemId.value = null
        _selectedFolderFilter.value = null
        _deletionFilter.value = MasterDeletionFilter.ALL
        _selectedGalleryIds.value = emptySet()
    }

    fun selectTab(tabIndex: Int) {
        _activeTab.value = tabIndex
        _selectedGalleryIds.value = emptySet()
    }

    fun toggleGridView() {
        _isGridView.value = !_isGridView.value
    }

    fun openLightbox(itemId: Long) {
        _lightboxItemId.value = itemId
    }

    fun closeLightbox() {
        _lightboxItemId.value = null
    }

    fun selectFolderFilter(folder: String?) {
        _selectedFolderFilter.value = folder
    }

    fun setDeletionFilter(filter: MasterDeletionFilter) {
        _deletionFilter.value = filter
    }

    fun toggleGallerySelection(itemId: Long) {
        val current = _selectedGalleryIds.value
        _selectedGalleryIds.value = if (itemId in current) current - itemId else current + itemId
    }

    fun clearGallerySelection() {
        _selectedGalleryIds.value = emptySet()
    }

    fun setOnlineOnlyFilter(enabled: Boolean) {
        _onlineOnlyFilter.value = enabled
    }

    fun removeDevice(device: PairedDeviceEntity) {
        viewModelScope.launch {
            val res = vaultRepository.removePairedDevice(device.deviceId)
            res.fold(
                onSuccess = {
                    if (_selectedDeviceId.value == device.deviceId) {
                        _selectedDeviceId.value = null
                    }
                    _events.emit("Removed '${device.deviceName}' from paired fleet")
                },
                onFailure = { err ->
                    _events.emit(err.message ?: "Unable to remove device")
                }
            )
        }
    }

    fun purgeOfflineStaleDevices() {
        viewModelScope.launch {
            val res = vaultRepository.purgeStaleOfflineDevices()
            res.fold(
                onSuccess = { count ->
                    _events.emit(
                        if (count > 0) "Cleaned $count offline stale peer(s) from fleet & relay"
                        else "No offline stale peers found"
                    )
                },
                onFailure = { err ->
                    _events.emit(err.message ?: "Unable to clean offline peers")
                }
            )
        }
    }

    fun setMasterExclusionRetainRemote(retain: Boolean) {
        securityPreferences.setMasterExclusionRetainRemote(retain)
        viewModelScope.launch {
            _events.emit(
                if (retain) "No-Cascade Retention ON: Local deletes mark 'Deleted Locally' & preserve Master copy"
                else "No-Cascade Retention OFF: Local permanent deletes also clear Master backup"
            )
        }
    }

    fun setAutoSyncOnLockEnabled(enabled: Boolean) {
        securityPreferences.setAutoSyncOnLockEnabled(enabled)
        viewModelScope.launch {
            _events.emit(
                if (enabled) "Automatic Master Vault sync enabled"
                else "Automatic Master Vault sync paused"
            )
        }
    }

    fun connectRelay(url: String, roomKey: String = securityPreferences.state.value.relayRoomKey) {
        vaultRelayClient.connect(url, roomKey)
        viewModelScope.launch {
            _events.emit("Relay endpoint updated: ${url.trim()} (Room: ${roomKey.trim().ifBlank { SecurityPreferences.DEFAULT_RELAY_ROOM_KEY }})")
        }
    }

    fun fetchMetadataViaRelay(device: PairedDeviceEntity) {
        if (!device.consentGranted) {
            viewModelScope.launch {
                _events.emit("Enable opt-in consent on ${device.deviceName} before fetching via Relay")
            }
            return
        }
        viewModelScope.launch {
            val res = vaultRepository.fetchMetadataViaRelay(device.deviceId)
            res.fold(
                onSuccess = { items ->
                    val deletedCount = items.count { it.deletedLocally }
                    _events.emit(
                        "Relay synced ${items.size} item(s) ($deletedCount Deleted Locally) · Metadata & thumbnails only"
                    )
                },
                onFailure = { err ->
                    _events.emit(err.message ?: "Relay metadata fetch failed")
                }
            )
        }
    }

    fun getCachedThumbnail(item: CompanionMediaEntity): Bitmap? {
        val path = item.thumbnailPreviewPath
        if (path.isBlank()) return null
        return thumbCache[path]?.takeUnless { it.isRecycled }
    }

    fun loadThumbnail(item: CompanionMediaEntity) {
        val path = item.thumbnailPreviewPath
        if (path.isBlank()) return
        if (thumbCache[path]?.isRecycled == false) return
        viewModelScope.launch {
            val bmp = vaultRepository.decryptCompanionThumbnailBitmap(item)
            if (bmp != null) {
                thumbCache[path] = bmp
                _thumbVersion.value++
            }
        }
    }

    fun getCachedLightboxBitmap(item: CompanionMediaEntity): Bitmap? {
        val key = item.encryptedBackupPath.ifBlank { item.thumbnailPreviewPath }
        if (key.isBlank()) return null
        return lightboxCache[key]?.takeUnless { it.isRecycled }
            ?: thumbCache[item.thumbnailPreviewPath]?.takeUnless { it.isRecycled }
    }

    fun loadLightboxBitmap(item: CompanionMediaEntity) {
        val hasLocalOriginal = item.encryptedBackupPath.isNotBlank() && File(item.encryptedBackupPath).exists()
        val key = item.encryptedBackupPath.ifBlank { item.thumbnailPreviewPath }
        if (key.isNotBlank() && lightboxCache[key]?.isRecycled != false) {
            viewModelScope.launch {
                val bmp = vaultRepository.decryptCompanionLightboxBitmap(item)
                if (bmp != null) {
                    lightboxCache[key] = bmp
                    _thumbVersion.value++
                }
            }
        }
        if (!item.isVideo && !hasLocalOriginal && item.remoteSyncId.isNotBlank()) {
            val statusKey = "${item.deviceId}::${item.remoteSyncId}"
            val curStatus = originalPhotoStatus.value[statusKey]
            if (curStatus != "FETCHING") {
                viewModelScope.launch {
                    vaultRepository.requestOriginalPhotoViaRelay(item.deviceId, item.remoteSyncId)
                }
            }
        }
    }

    fun requestOriginalPhoto(item: CompanionMediaEntity) {
        if (item.isVideo || item.remoteSyncId.isBlank()) return
        viewModelScope.launch {
            vaultRepository.requestOriginalPhotoViaRelay(item.deviceId, item.remoteSyncId)
        }
    }

    fun pairNewDevice(name: String, model: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val res = vaultRepository.pairCompanionDevice(name, model)
            res.fold(
                onSuccess = { device ->
                    _events.emit("Paired '${device.deviceName}' with isolated namespace vault_remote/${device.deviceId}")
                    onDone(null)
                },
                onFailure = { err ->
                    onDone(err.message ?: "Unable to pair device")
                }
            )
        }
    }

    fun toggleConsent(device: PairedDeviceEntity, granted: Boolean) {
        viewModelScope.launch {
            vaultRepository.setDeviceConsent(device.deviceId, granted)
            _events.emit(
                if (granted) "Opt-in remote gallery enabled for ${device.deviceName}"
                else "Remote gallery consent revoked on ${device.deviceName}"
            )
        }
    }

    fun rotateDeviceKey(device: PairedDeviceEntity) {
        viewModelScope.launch {
            vaultRepository.rotateCompanionDeviceKey(device.deviceId)
            _events.emit("Rotated encryption key for ${device.deviceName} to v${device.keyVersion + 1}")
        }
    }

    fun remoteLockItems(
        device: PairedDeviceEntity,
        items: List<CompanionMediaEntity>,
        targetFolder: String,
        hideFromGallery: Boolean
    ) {
        if (!device.consentGranted) {
            viewModelScope.launch { _events.emit("Explicit opt-in consent is required on ${device.deviceName}") }
            return
        }
        if (items.isEmpty()) return
        viewModelScope.launch {
            items.forEach { item ->
                vaultRepository.remoteLockCompanionItem(
                    deviceId = device.deviceId,
                    itemId = item.id,
                    targetFolder = targetFolder,
                    hideFromGallery = hideFromGallery
                )
            }
            clearGallerySelection()
            _events.emit(
                "Locked ${items.size} item(s) inside vault_remote/${device.deviceId}/$targetFolder" +
                    if (hideFromGallery) " (removed from public gallery)" else ""
            )
        }
    }

    fun remoteUnlockItem(device: PairedDeviceEntity, item: CompanionMediaEntity) {
        viewModelScope.launch {
            vaultRepository.remoteUnlockCompanionItem(device.deviceId, item.id)
            _events.emit("Unlocked '${item.title}' back to ${device.deviceName} gallery")
        }
    }

    fun remoteMoveItem(device: PairedDeviceEntity, item: CompanionMediaEntity, targetFolder: String) {
        viewModelScope.launch {
            vaultRepository.remoteMoveCompanionItem(device.deviceId, item.id, targetFolder)
            _events.emit("Moved '${item.title}' to '$targetFolder'")
        }
    }

    fun remoteDeleteItem(device: PairedDeviceEntity, item: CompanionMediaEntity) {
        viewModelScope.launch {
            vaultRepository.remoteDeleteCompanionItem(device.deviceId, item.id)
            _events.emit("Shredded '${item.title}' from Master Vault (${device.deviceName})")
        }
    }

    override fun onCleared() {
        SecureActivityGuard.wipeBitmapCache(thumbCache)
        SecureActivityGuard.wipeBitmapCache(lightboxCache)
        super.onCleared()
    }
}
