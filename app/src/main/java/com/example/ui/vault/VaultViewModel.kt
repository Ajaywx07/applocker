package com.example.ui.vault

import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.calculator.PinRouter
import com.example.core.data.local.AuditLogEntity
import com.example.core.data.local.HiddenNoteEntity
import com.example.core.data.local.IntruderLogEntity
import com.example.core.data.local.StorageDiagnostics
import com.example.core.data.local.VaultFolderEntity
import com.example.core.data.local.VaultMediaEntity
import com.example.core.data.local.VaultRepository
import com.example.core.security.AliasManager
import com.example.core.security.AliasSwitchResult
import com.example.core.security.BiometricTargetMode
import com.example.core.security.DeleteOriginalsResult
import com.example.core.security.LauncherAliasOption
import com.example.core.security.SecureActivityGuard
import com.example.core.security.SecurityPreferences
import com.example.core.security.SecuritySettingsState
import com.example.core.security.VaultMode
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class VaultDestination { DASHBOARD, VIEWER, SETTINGS_GATE, SETTINGS, MASTER_CONSOLE }

enum class VaultCategory(val label: String) {
    HOME("Home"),
    ALL_PHOTOS("Photos"),
    VIDEOS("Videos"),
    FILES("Files"),
    FOLDERS("Folders"),
    NOTES("Notes"),
    TRASH("Trash")
}

class VaultViewModel(
    val mode: VaultMode,
    private val vaultRepository: VaultRepository,
    private val securityPreferences: SecurityPreferences,
    private val startInMasterConsole: Boolean
) : ViewModel() {

    private val _destination = MutableStateFlow(
        if (startInMasterConsole) VaultDestination.MASTER_CONSOLE else VaultDestination.DASHBOARD
    )
    val destination: StateFlow<VaultDestination> = _destination.asStateFlow()

    private val _selectedCategory = MutableStateFlow(VaultCategory.HOME)
    val selectedCategory: StateFlow<VaultCategory> = _selectedCategory.asStateFlow()

    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    val selectedFolderFilter: StateFlow<String?> = _selectedFolderFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isGridView = MutableStateFlow(true)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _viewerItemId = MutableStateFlow<Long?>(null)
    val viewerItemId: StateFlow<Long?> = _viewerItemId.asStateFlow()

    private val _pendingExportFile = MutableStateFlow<VaultMediaEntity?>(null)
    val pendingExportFile: StateFlow<VaultMediaEntity?> = _pendingExportFile.asStateFlow()

    private val _diagnostics = MutableStateFlow<StorageDiagnostics?>(null)
    val diagnostics: StateFlow<StorageDiagnostics?> = _diagnostics.asStateFlow()

    private val _showFakeCrashOverlay = MutableStateFlow(false)
    val showFakeCrashOverlay: StateFlow<Boolean> = _showFakeCrashOverlay.asStateFlow()

    private val rawBitmapCache = mutableMapOf<String, Bitmap>()
    private val _bitmapCacheVersion = MutableStateFlow(0)
    val bitmapCacheVersion: StateFlow<Int> = _bitmapCacheVersion.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    data class PendingDeleteRequest(
        val intentSender: IntentSender,
        val count: Int,
        val encryptedCount: Int
    )

    private val _deleteRequests = MutableSharedFlow<PendingDeleteRequest>()
    val deleteRequests = _deleteRequests.asSharedFlow()

    val securityState: StateFlow<SecuritySettingsState> = securityPreferences.state

    val activeMedia: StateFlow<List<VaultMediaEntity>> = vaultRepository.observeActiveMedia(mode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val trashedMedia: StateFlow<List<VaultMediaEntity>> = vaultRepository.observeTrashedMedia(mode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val folders: StateFlow<List<VaultFolderEntity>> = vaultRepository.observeFolders(mode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val hiddenNotes: StateFlow<List<HiddenNoteEntity>> = vaultRepository.observeHiddenNotes(mode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = vaultRepository.observeAuditLogs(mode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val intruderLogs: StateFlow<List<IntruderLogEntity>> = vaultRepository.observeIntruderLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var failedSettingsGateAttempts = 0

    init {
        viewModelScope.launch {
            vaultRepository.ensureDefaultFolders(mode)
            if (mode == VaultMode.DECOY) {
                vaultRepository.ensureDecoySamplesIfEmpty()
            }
            vaultRepository.purgeExpiredTrash(mode)
            refreshDiagnostics()
        }
        viewModelScope.launch {
            vaultRepository.observeActiveMedia(mode).collect { refreshDiagnostics() }
        }
    }

    fun navigateTo(dest: VaultDestination) {
        _destination.value = dest
        if (dest == VaultDestination.SETTINGS || dest == VaultDestination.DASHBOARD) {
            refreshDiagnostics()
        }
    }

    fun selectCategory(category: VaultCategory) {
        _selectedCategory.value = category
        _selectedIds.value = emptySet()
        if (category != VaultCategory.FOLDERS) {
            _selectedFolderFilter.value = null
        }
    }

    fun selectFolderFilter(folder: String?) {
        _selectedFolderFilter.value = folder
        _selectedIds.value = emptySet()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleViewMode() {
        _isGridView.value = !_isGridView.value
    }

    fun toggleSelection(id: Long) {
        val current = _selectedIds.value
        _selectedIds.value = if (id in current) current - id else current + id
    }

    fun selectAllVisible(items: List<VaultMediaEntity>) {
        _selectedIds.value = items.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    /**
     * Opens Settings directly by default once vault is already unlocked,
     * or presents the extra PIN gate when the user enables "Lock Settings Separately".
     */
    fun openSettings() {
        if (securityPreferences.state.value.requirePinForSettings) {
            _destination.value = VaultDestination.SETTINGS_GATE
        } else {
            _destination.value = VaultDestination.SETTINGS
            refreshDiagnostics()
        }
    }

    fun openSettingsGate() = openSettings()

    fun verifySettingsGate(pin: String): Boolean {
        val ok = when (mode) {
            VaultMode.PRIMARY -> securityPreferences.verifyPrimaryPin(pin)
            VaultMode.DECOY -> securityPreferences.verifyDecoyPin(pin)
        }
        if (ok) {
            failedSettingsGateAttempts = 0
            _destination.value = VaultDestination.SETTINGS
            refreshDiagnostics()
        } else {
            failedSettingsGateAttempts++
            val masked = if (pin.isEmpty()) "empty" else "${"*".repeat(pin.length)} (${pin.length} digits)"
            viewModelScope.launch {
                vaultRepository.recordIntruderAttempt("Settings Gate (${mode.name})", masked)
            }
            if (failedSettingsGateAttempts >= 3 && securityPreferences.state.value.fakeCrashEnabled) {
                _showFakeCrashOverlay.value = true
            }
        }
        return ok
    }

    fun dismissFakeCrash() {
        _showFakeCrashOverlay.value = false
    }

    fun openViewer(item: VaultMediaEntity) {
        if (item.isDocumentFile) {
            viewModelScope.launch {
                _messages.emit("Use Unlock/Save to decrypt '${item.title}'")
            }
            return
        }
        _viewerItemId.value = item.id
        _destination.value = VaultDestination.VIEWER
        if (!item.isVideo) {
            loadDecryptedBitmap(item, maxDim = 1600)
        }
    }

    fun closeViewer() {
        _viewerItemId.value = null
        _destination.value = VaultDestination.DASHBOARD
    }

    fun getCachedBitmap(item: VaultMediaEntity, maxDim: Int): Bitmap? {
        if (item.isDocumentFile) return null
        return rawBitmapCache["${item.encryptedFilePath}@$maxDim"]
            ?.takeUnless { it.isRecycled }
    }

    fun loadDecryptedBitmap(item: VaultMediaEntity, maxDim: Int) {
        if (item.isDocumentFile) return
        val key = "${item.encryptedFilePath}@$maxDim"
        if (rawBitmapCache.containsKey(key) && rawBitmapCache[key]?.isRecycled == false) return
        viewModelScope.launch {
            val bmp = vaultRepository.decryptThumbnailBitmap(item, maxDim)
            if (bmp != null) {
                rawBitmapCache[key] = bmp
                _bitmapCacheVersion.value++
            }
        }
    }

    suspend fun decryptVideoBytes(item: VaultMediaEntity): ByteArray? =
        vaultRepository.decryptRawBytes(item)

    fun wipeMemoryCaches() {
        SecureActivityGuard.wipeBitmapCache(rawBitmapCache)
        _bitmapCacheVersion.value++
    }

    fun importMedia(uris: List<Uri>, folderOverride: String? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val targetFolder = folderOverride ?: _selectedFolderFilter.value ?: "General"
            val encryptedUris = mutableListOf<Uri>()
            uris.forEach { uri ->
                val result = vaultRepository.importMediaUri(mode, uri, targetFolder)
                if (result.isSuccess) {
                    encryptedUris.add(uri)
                }
            }
            refreshDiagnostics()
            if (encryptedUris.isEmpty()) {
                _messages.emit("Unable to read selected media")
                return@launch
            }
            when (val del = vaultRepository.deleteOriginalsAfterEncrypt(encryptedUris)) {
                is DeleteOriginalsResult.DeletedDirectly -> {
                    if (del.count > 0) {
                        vaultRepository.recordDeletedOriginalsAudit(mode, del.count)
                        _messages.emit("Encrypted ${encryptedUris.size} item(s) & removed ${del.count} original(s)")
                    } else {
                        _messages.emit("Encrypted ${encryptedUris.size} item(s) into '$targetFolder'")
                    }
                }
                is DeleteOriginalsResult.RequiresUserConsent -> {
                    if (del.alreadyDeletedCount > 0) {
                        vaultRepository.recordDeletedOriginalsAudit(mode, del.alreadyDeletedCount)
                    }
                    _deleteRequests.emit(
                        PendingDeleteRequest(
                            intentSender = del.intentSender,
                            count = del.pendingCount,
                            encryptedCount = encryptedUris.size
                        )
                    )
                }
                is DeleteOriginalsResult.SandboxedReadOnly -> {
                    _messages.emit(
                        "Encrypted ${encryptedUris.size} item(s) into '$targetFolder'. Use Gallery (Auto-Delete) to also wipe originals."
                    )
                }
            }
        }
    }

    fun onOriginalDeleteConsentResult(granted: Boolean, deletedCount: Int, encryptedCount: Int) {
        viewModelScope.launch {
            if (granted) {
                vaultRepository.recordDeletedOriginalsAudit(mode, deletedCount)
                _messages.emit("Encrypted $encryptedCount item(s) & deleted $deletedCount original(s) from Gallery")
            } else {
                _messages.emit("Encrypted $encryptedCount item(s). Original copies kept in Gallery.")
            }
        }
    }

    fun importDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val targetFolder = _selectedFolderFilter.value ?: "Documents"
            var successCount = 0
            uris.forEach { uri ->
                val result = vaultRepository.importMediaUri(mode, uri, targetFolder)
                if (result.isSuccess) successCount++
            }
            refreshDiagnostics()
            _messages.emit("Locked $successCount file(s) with AES-256-GCM")
        }
    }

    fun markPendingDocumentExport(item: VaultMediaEntity?) {
        _pendingExportFile.value = item
    }

    fun unlockAndExportDocument(item: VaultMediaEntity, destinationUri: Uri) {
        viewModelScope.launch {
            val res = vaultRepository.unlockAndExportDocument(mode, item, destinationUri)
            _pendingExportFile.value = null
            clearSelection()
            refreshDiagnostics()
            res.fold(
                onSuccess = { _messages.emit("Unlocked & saved '${item.title}'") },
                onFailure = { err -> _messages.emit(err.message ?: "Unable to unlock file") }
            )
        }
    }

    fun createFolder(name: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val res = vaultRepository.createFolder(mode, name)
            res.fold(
                onSuccess = {
                    _messages.emit("Created folder '${name.trim()}'")
                    onDone(null)
                },
                onFailure = { onDone(it.message ?: "Invalid folder name") }
            )
        }
    }

    fun unlockAndRestoreToGallery(items: List<VaultMediaEntity>, onViewerClosed: Boolean = false) {
        if (items.isEmpty()) return
        val mediaOnly = items.filter { !it.isDocumentFile }
        if (mediaOnly.isEmpty()) {
            viewModelScope.launch { _messages.emit("Use Save/Export to unlock documents") }
            return
        }
        viewModelScope.launch {
            val res = vaultRepository.unlockAndRestoreToGallery(mode, mediaOnly)
            clearSelection()
            refreshDiagnostics()
            if (onViewerClosed) closeViewer()
            res.fold(
                onSuccess = { count -> _messages.emit("Unlocked & restored $count item(s) to Gallery") },
                onFailure = { err -> _messages.emit(err.message ?: "Unable to restore to gallery") }
            )
        }
    }

    fun moveItemsToFolder(items: List<VaultMediaEntity>, targetFolder: String) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            vaultRepository.moveItemsToFolder(mode, items.map { it.id }, targetFolder)
            clearSelection()
            refreshDiagnostics()
            _messages.emit("Moved ${items.size} item(s) to '$targetFolder'")
        }
    }

    fun moveToTrash(items: List<VaultMediaEntity>, closeViewerAfter: Boolean = false) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            vaultRepository.moveToTrash(mode, items)
            clearSelection()
            if (closeViewerAfter) closeViewer()
            refreshDiagnostics()
            _messages.emit("Moved ${items.size} item(s) to Trash")
        }
    }

    fun restoreFromTrash(items: List<VaultMediaEntity>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            vaultRepository.restoreFromTrash(mode, items)
            clearSelection()
            refreshDiagnostics()
            _messages.emit("Restored ${items.size} item(s)")
        }
    }

    fun deletePermanently(items: List<VaultMediaEntity>, closeViewerAfter: Boolean = false) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            vaultRepository.deletePermanently(mode, items)
            clearSelection()
            if (closeViewerAfter) closeViewer()
            refreshDiagnostics()
            _messages.emit("Permanently shredded ${items.size} item(s)")
        }
    }

    fun saveHiddenNote(id: Long, title: String, body: String) {
        viewModelScope.launch {
            vaultRepository.saveHiddenNote(mode, id, title, body)
            _messages.emit("Note encrypted and saved")
        }
    }

    fun deleteHiddenNote(id: Long) {
        viewModelScope.launch {
            vaultRepository.deleteHiddenNote(mode, id)
            _messages.emit("Note deleted")
        }
    }

    fun exportEncryptedBackup(uri: Uri) {
        viewModelScope.launch {
            val res = vaultRepository.exportEncryptedBackup(mode, uri)
            res.fold(
                onSuccess = { count -> _messages.emit("Exported $count item(s) to encrypted backup") },
                onFailure = { err -> _messages.emit(err.message ?: "Backup failed") }
            )
        }
    }

    fun importEncryptedBackup(uri: Uri) {
        viewModelScope.launch {
            val res = vaultRepository.importEncryptedBackup(mode, uri)
            refreshDiagnostics()
            res.fold(
                onSuccess = { count -> _messages.emit("Restored $count item(s) from encrypted backup") },
                onFailure = { err -> _messages.emit(err.message ?: "Restore failed") }
            )
        }
    }

    fun rotateKeys() {
        viewModelScope.launch {
            val result = vaultRepository.rotateEncryptionKeys(mode)
            wipeMemoryCaches()
            refreshDiagnostics()
            result.fold(
                onSuccess = { version -> _messages.emit("Rotated encrypted storage to key v$version") },
                onFailure = { err -> _messages.emit(err.message ?: "Key rotation failed") }
            )
        }
    }

    fun runCleanup() {
        viewModelScope.launch {
            val removed = vaultRepository.runStorageCleanup(mode)
            refreshDiagnostics()
            _messages.emit(
                if (removed == 0) "Storage is clean — no orphan blobs found"
                else "Removed $removed orphan encrypted blob(s)"
            )
        }
    }

    fun clearIntruderLogs() {
        viewModelScope.launch {
            vaultRepository.clearIntruderLogs()
            _messages.emit("Intruder logs cleared")
        }
    }

    fun panicWipe(onComplete: () -> Unit) {
        viewModelScope.launch {
            wipeMemoryCaches()
            vaultRepository.duressPanicWipe(mode)
            onComplete()
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            _diagnostics.value = vaultRepository.getDiagnostics(mode)
        }
    }

    // --- Settings Mutations (Primary & Decoy only; Master PIN never exposed here) ---
    fun changePrimaryPin(currentPin: String, newPin: String): String? {
        val state = securityPreferences.state.value
        if (state.requireCurrentPinToChange && !securityPreferences.verifyPrimaryPin(currentPin)) {
            return "Current Primary PIN is incorrect"
        }
        if (!PinRouter.isPlainDigitPinCandidate(newPin)) {
            return "PIN must be 4 to 12 digits only"
        }
        if (securityPreferences.isPinColliding(newPin, exclude = "PRIMARY")) {
            return "Please choose a different PIN"
        }
        securityPreferences.setPrimaryPin(newPin)
        viewModelScope.launch { _messages.emit("Primary PIN updated") }
        return null
    }

    fun setOrChangeDecoyPin(currentPrimaryPin: String, newDecoyPin: String): String? {
        val state = securityPreferences.state.value
        if (state.requireCurrentPinToChange && !securityPreferences.verifyPrimaryPin(currentPrimaryPin)) {
            return "Current Primary PIN is incorrect"
        }
        if (!PinRouter.isPlainDigitPinCandidate(newDecoyPin)) {
            return "Decoy PIN must be 4 to 12 digits only"
        }
        if (securityPreferences.isPinColliding(newDecoyPin, exclude = "DECOY")) {
            return "Please choose a different PIN"
        }
        securityPreferences.setDecoyPin(newDecoyPin)
        viewModelScope.launch { _messages.emit("Fake (Decoy) Password enabled!") }
        return null
    }

    fun disableDecoyPin() {
        securityPreferences.clearDecoyPin()
        viewModelScope.launch { _messages.emit("Fake (Decoy) Password removed") }
    }

    fun setRequireCurrentPin(required: Boolean) = securityPreferences.setRequireCurrentPinToChange(required)
    fun setRequirePinForSettings(required: Boolean) = securityPreferences.setRequirePinForSettings(required)
    fun setFlagSecureEnabled(enabled: Boolean) = securityPreferences.setFlagSecureEnabled(enabled)
    fun setBiometric(enabled: Boolean, target: BiometricTargetMode) = securityPreferences.setBiometricConfig(enabled, target)
    fun setAutoLockSeconds(seconds: Int) = securityPreferences.setAutoLockSeconds(seconds)
    fun setTrashRetentionDays(days: Int) = securityPreferences.setTrashRetentionDays(days)
    fun setThumbnailQualityPx(px: Int) = securityPreferences.setThumbnailQualityPx(px)
    fun setGridColumns(columns: Int) = securityPreferences.setGridColumns(columns)
    fun setThemeMode(mode: ThemeMode) = securityPreferences.setThemeMode(mode)
    fun setAccentPreset(accent: AccentPreset) = securityPreferences.setAccentPreset(accent)
    fun setAlias(alias: LauncherAliasOption) = securityPreferences.setAlias(alias)

    fun applyLauncherAlias(context: Context, alias: LauncherAliasOption): AliasSwitchResult {
        val result = AliasManager.switchLauncherAlias(context, alias)
        if (result.success) {
            securityPreferences.setAlias(alias)
        } else {
            val activeSystem = AliasManager.detectActiveManifestAlias(context)
            if (activeSystem != null && activeSystem != securityPreferences.state.value.activeAlias) {
                securityPreferences.setAlias(activeSystem)
            }
        }
        return result
    }

    fun syncActiveAliasFromSystem(context: Context) {
        val currentSaved = securityPreferences.state.value.activeAlias
        AliasManager.ensurePersistedAliasApplied(context, currentSaved)
    }

    fun setFakeCrashEnabled(enabled: Boolean) = securityPreferences.setFakeCrashEnabled(enabled)
    fun setShakeToCloseEnabled(enabled: Boolean) = securityPreferences.setShakeToCloseEnabled(enabled)
    fun setFaceDownAutoLockEnabled(enabled: Boolean) = securityPreferences.setFaceDownAutoLockEnabled(enabled)
    fun setIntruderAlertEnabled(enabled: Boolean) = securityPreferences.setIntruderAlertEnabled(enabled)
    fun setDuressWipeEnabled(enabled: Boolean) = securityPreferences.setDuressWipeEnabled(enabled)

    override fun onCleared() {
        wipeMemoryCaches()
        super.onCleared()
    }
}
