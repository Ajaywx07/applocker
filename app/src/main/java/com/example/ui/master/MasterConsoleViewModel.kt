package com.example.ui.master

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.local.CompanionMediaEntity
import com.example.core.data.local.PairedDeviceEntity
import com.example.core.data.local.VaultRepository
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

class MasterConsoleViewModel(
    private val vaultRepository: VaultRepository
) : ViewModel() {

    private val _selectedDeviceId = MutableStateFlow<String?>(null)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId.asStateFlow()

    private val _activeTab = MutableStateFlow(0) // 0 = Device Vault Folders, 1 = Target Device Gallery (Opt-In)
    val activeTab: StateFlow<Int> = _activeTab.asStateFlow()

    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    val selectedFolderFilter: StateFlow<String?> = _selectedFolderFilter.asStateFlow()

    private val _selectedGalleryIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedGalleryIds: StateFlow<Set<Long>> = _selectedGalleryIds.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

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
        viewModelScope.launch {
            vaultRepository.ensureInitialPairedDevices()
        }
    }

    fun selectDevice(deviceId: String?) {
        _selectedDeviceId.value = deviceId
        _activeTab.value = 0
        _selectedFolderFilter.value = null
        _selectedGalleryIds.value = emptySet()
    }

    fun selectTab(tabIndex: Int) {
        _activeTab.value = tabIndex
        _selectedGalleryIds.value = emptySet()
    }

    fun selectFolderFilter(folder: String?) {
        _selectedFolderFilter.value = folder
    }

    fun toggleGallerySelection(itemId: Long) {
        val current = _selectedGalleryIds.value
        _selectedGalleryIds.value = if (itemId in current) current - itemId else current + itemId
    }

    fun clearGallerySelection() {
        _selectedGalleryIds.value = emptySet()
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
            _events.emit("Shredded '${item.title}' from vault_remote/${device.deviceId}")
        }
    }
}
