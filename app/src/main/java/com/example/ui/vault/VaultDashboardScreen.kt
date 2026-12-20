package com.example.ui.vault

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.data.local.HiddenNoteEntity
import com.example.core.data.local.VaultFolderEntity
import com.example.core.data.local.VaultMediaEntity
import com.example.core.security.VaultMode
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale

import androidx.compose.material3.ModalBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultDashboardScreen(
    viewModel: VaultViewModel,
    onHidePhotosFromPicker: () -> Unit,
    onHidePhotosFromGallery: () -> Unit,
    onHideVideosFromPicker: () -> Unit,
    onHideVideosFromGallery: () -> Unit,
    onLockFiles: () -> Unit,
    onExportDocument: (VaultMediaEntity) -> Unit,
    onExportBackup: () -> Unit,
    onLockAndExit: () -> Unit
) {
    val activeItems by viewModel.activeMedia.collectAsStateWithLifecycle()
    val trashedItems by viewModel.trashedMedia.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val notes by viewModel.hiddenNotes.collectAsStateWithLifecycle()
    val intruderLogs by viewModel.intruderLogs.collectAsStateWithLifecycle()
    val category by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val folderFilter by viewModel.selectedFolderFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val cacheVersion by viewModel.bitmapCacheVersion.collectAsStateWithLifecycle()
    val securityState by viewModel.securityState.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var searchExpanded by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<HiddenNoteEntity?>(null) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showFakePinDialog by remember { mutableStateOf(false) }
    var pendingImportKind by remember { mutableStateOf<String?>(null) } // "PHOTOS" or "VIDEOS"
    var confirmPermanentDeleteItems by remember { mutableStateOf<List<VaultMediaEntity>?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val isDecoy = viewModel.mode == VaultMode.DECOY
    val screenTitle = when {
        category == VaultCategory.HOME && isDecoy -> stringResource(R.string.decoy_vault_title)
        category == VaultCategory.HOME -> stringResource(R.string.vault_title)
        else -> category.label
    }

    val photoItems = remember(activeItems) { activeItems.filter { it.isImageFile } }
    val videoItems = remember(activeItems) { activeItems.filter { it.isVideo } }
    val fileItems = remember(activeItems) { activeItems.filter { it.isDocumentFile } }

    val filteredMedia = remember(activeItems, trashedItems, photoItems, videoItems, fileItems, category, folderFilter, searchQuery) {
        val base = when (category) {
            VaultCategory.HOME -> emptyList()
            VaultCategory.ALL_PHOTOS -> photoItems
            VaultCategory.VIDEOS -> videoItems
            VaultCategory.FILES -> fileItems
            VaultCategory.FOLDERS -> if (folderFilter == null) activeItems else activeItems.filter { it.album == folderFilter }
            VaultCategory.TRASH -> trashedItems
            VaultCategory.NOTES -> emptyList()
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) base
        else base.filter {
            it.title.contains(q, ignoreCase = true) || it.album.contains(q, ignoreCase = true)
        }
    }

    val selectedEntities = remember(filteredMedia, selectedIds) {
        filteredMedia.filter { it.id in selectedIds }
    }
    val inSelectionMode = selectedIds.isNotEmpty()

    BackHandler(enabled = inSelectionMode || category != VaultCategory.HOME) {
        if (inSelectionMode) {
            viewModel.clearSelection()
        } else {
            viewModel.selectCategory(VaultCategory.HOME)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection")
                        }
                    },
                    title = { Text("${selectedEntities.size} selected") },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllVisible(filteredMedia) }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                        if (category == VaultCategory.TRASH) {
                            IconButton(onClick = { viewModel.restoreFromTrash(selectedEntities) }) {
                                Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore")
                            }
                            IconButton(onClick = { viewModel.deletePermanently(selectedEntities) }) {
                                Icon(Icons.Default.DeleteForever, contentDescription = "Delete permanently")
                            }
                        } else {
                            if (selectedEntities.any { !it.isDocumentFile }) {
                                IconButton(onClick = { viewModel.unlockAndRestoreToGallery(selectedEntities) }) {
                                    Icon(Icons.Default.LockOpen, contentDescription = "Unlock to Gallery")
                                }
                            }
                            IconButton(onClick = { showMoveFolderDialog = true }) {
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move to folder")
                            }
                            IconButton(onClick = { viewModel.moveToTrash(selectedEntities) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Move to trash")
                            }
                            IconButton(onClick = { confirmPermanentDeleteItems = selectedEntities }) {
                                Icon(
                                    Icons.Default.DeleteForever,
                                    contentDescription = "Permanently delete",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        if (category != VaultCategory.HOME) {
                            IconButton(
                                onClick = { viewModel.selectCategory(VaultCategory.HOME) },
                                modifier = Modifier.testTag("vault_back_home_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                            }
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = screenTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isDecoy) "Private storage"
                                else "AES-256-GCM · ${activeItems.size} locked items",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        if (category != VaultCategory.HOME && category != VaultCategory.NOTES) {
                            IconButton(
                                onClick = {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) viewModel.updateSearchQuery("")
                                },
                                modifier = Modifier.testTag("vault_search_button")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.cd_search))
                            }
                            if (category != VaultCategory.FILES) {
                                IconButton(
                                    onClick = { viewModel.toggleViewMode() },
                                    modifier = Modifier.testTag("vault_view_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                        contentDescription = stringResource(R.string.cd_toggle_view)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { viewModel.openSettings() },
                            modifier = Modifier.testTag("open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.cd_settings)
                            )
                        }
                        IconButton(
                            onClick = onLockAndExit,
                            modifier = Modifier.testTag("lock_exit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(R.string.cd_lock_vault),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                NavigationBarItem(
                    selected = category == VaultCategory.HOME,
                    onClick = { viewModel.selectCategory(VaultCategory.HOME) },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Home") },
                    label = { Text("Home", maxLines = 1) },
                    modifier = Modifier.testTag("nav_home")
                )
                NavigationBarItem(
                    selected = category == VaultCategory.ALL_PHOTOS,
                    onClick = { viewModel.selectCategory(VaultCategory.ALL_PHOTOS) },
                    icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = "Photos") },
                    label = { Text("Photos", maxLines = 1) },
                    modifier = Modifier.testTag("nav_photos")
                )
                NavigationBarItem(
                    selected = category == VaultCategory.VIDEOS,
                    onClick = { viewModel.selectCategory(VaultCategory.VIDEOS) },
                    icon = { Icon(Icons.Default.Videocam, contentDescription = "Videos") },
                    label = { Text("Videos", maxLines = 1) },
                    modifier = Modifier.testTag("nav_videos")
                )
                NavigationBarItem(
                    selected = category == VaultCategory.FILES,
                    onClick = { viewModel.selectCategory(VaultCategory.FILES) },
                    icon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = "Files") },
                    label = { Text("Files", maxLines = 1) },
                    modifier = Modifier.testTag("nav_files")
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { viewModel.openSettings() },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings", maxLines = 1) },
                    modifier = Modifier.testTag("nav_settings")
                )
            }
        },
        floatingActionButton = {
            when (category) {
                VaultCategory.HOME, VaultCategory.TRASH -> Unit
                VaultCategory.NOTES -> FloatingActionButton(
                    onClick = {
                        editingNote = null
                        showNoteDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_note_fab")
                ) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Add private note")
                }
                VaultCategory.FILES -> FloatingActionButton(
                    onClick = onLockFiles,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("lock_file_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Lock files")
                }
                VaultCategory.VIDEOS -> FloatingActionButton(
                    onClick = { pendingImportKind = "VIDEOS" },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("hide_video_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Hide videos")
                }
                else -> FloatingActionButton(
                    onClick = { pendingImportKind = "PHOTOS" },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_encrypted_media_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_media))
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
            ) {
                if (category == VaultCategory.HOME) {
                    VaultHomeDashboard(
                        isDecoy = isDecoy,
                        photoCount = photoItems.size,
                        videoCount = videoItems.size,
                        fileCount = fileItems.size,
                        folderCount = folders.size,
                        noteCount = notes.size,
                        trashCount = trashedItems.size,
                        intruderCount = intruderLogs.size,
                        diagnostics = diagnostics,
                        securityState = securityState,
                        onHidePhotos = { pendingImportKind = "PHOTOS" },
                        onHideVideos = { pendingImportKind = "VIDEOS" },
                        onLockFiles = onLockFiles,
                        onOpenCategory = { viewModel.selectCategory(it) },
                        onCreateFolder = { showCreateFolderDialog = true },
                        onCreateNote = {
                            editingNote = null
                            showNoteDialog = true
                        },
                        onOpenFakePinSetup = { showFakePinDialog = true },
                        onToggleShakeToClose = { viewModel.setShakeToCloseEnabled(it) },
                        onToggleFaceDownLock = { viewModel.setFaceDownAutoLockEnabled(it) },
                        onToggleFakeCrash = { viewModel.setFakeCrashEnabled(it) },
                        onExportBackup = onExportBackup,
                        onOpenSettings = { viewModel.openSettings() }
                    )
                } else {
                    AnimatedVisibility(visible = searchExpanded) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { viewModel.updateSearchQuery(it) },
                            placeholder = { Text("Search encrypted items or folders...") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (category == VaultCategory.FOLDERS) {
                        FolderStripRow(
                            folders = folders,
                            activeItems = activeItems,
                            selectedFolder = folderFilter,
                            onSelectFolder = { viewModel.selectFolderFilter(it) },
                            onCreateFolder = { showCreateFolderDialog = true }
                        )
                    }

                    if (category == VaultCategory.TRASH) {
                        val retDays = securityState.trashRetentionDays
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (retDays > 0) "Auto-shredded after $retDays days in Trash"
                                    else "Auto-purge disabled (manual delete only)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (trashedItems.isNotEmpty()) {
                                    TextButton(onClick = { viewModel.deletePermanently(trashedItems) }) {
                                        Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }

                    when {
                        category == VaultCategory.NOTES -> HiddenNotesList(
                            notes = notes,
                            onEdit = { note ->
                                editingNote = note
                                showNoteDialog = true
                            },
                            onDelete = { viewModel.deleteHiddenNote(it.id) },
                            onCreateNew = {
                                editingNote = null
                                showNoteDialog = true
                            }
                        )

                        filteredMedia.isEmpty() -> DashboardEmptyCard(
                            category = category,
                            folderName = folderFilter,
                            isDecoy = isDecoy,
                            onPickAction = when (category) {
                                VaultCategory.VIDEOS -> { { pendingImportKind = "VIDEOS" } }
                                VaultCategory.FILES -> onLockFiles
                                else -> { { pendingImportKind = "PHOTOS" } }
                            },
                            onCreateFolder = { showCreateFolderDialog = true }
                        )

                        category == VaultCategory.FILES -> LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredMedia, key = { it.id }) { item ->
                                LockedDocumentRow(
                                    item = item,
                                    selected = item.id in selectedIds,
                                    onTap = {
                                        if (inSelectionMode) viewModel.toggleSelection(item.id)
                                        else onExportDocument(item)
                                    },
                                    onLongPress = { viewModel.toggleSelection(item.id) },
                                    onExport = { onExportDocument(item) },
                                    onTrash = { viewModel.moveToTrash(listOf(item)) }
                                )
                            }
                        }

                        isGridView -> LazyVerticalGrid(
                            columns = GridCells.Fixed(securityState.gridColumns.coerceIn(2, 4)),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredMedia, key = { it.id }) { item ->
                                MediaGridTile(
                                    item = item,
                                    selected = item.id in selectedIds,
                                    inSelectionMode = inSelectionMode,
                                    thumbPx = securityState.thumbnailQualityPx,
                                    cacheVersion = cacheVersion,
                                    viewModel = viewModel,
                                    onTap = {
                                        if (inSelectionMode) viewModel.toggleSelection(item.id)
                                        else viewModel.openViewer(item)
                                    },
                                    onLongPress = { viewModel.toggleSelection(item.id) }
                                )
                            }
                        }

                        else -> LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredMedia, key = { it.id }) { item ->
                                MediaListRow(
                                    item = item,
                                    selected = item.id in selectedIds,
                                    isTrash = category == VaultCategory.TRASH,
                                    thumbPx = securityState.thumbnailQualityPx,
                                    cacheVersion = cacheVersion,
                                    viewModel = viewModel,
                                    onTap = {
                                        if (inSelectionMode) viewModel.toggleSelection(item.id)
                                        else viewModel.openViewer(item)
                                    },
                                    onLongPress = { viewModel.toggleSelection(item.id) },
                                    onUnlockToGallery = {
                                        if (item.isDocumentFile) onExportDocument(item)
                                        else viewModel.unlockAndRestoreToGallery(listOf(item))
                                    },
                                    onRestore = { viewModel.restoreFromTrash(listOf(item)) },
                                    onDeleteForever = { viewModel.deletePermanently(listOf(item)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name, onDone ->
                viewModel.createFolder(name) { err ->
                    if (err == null) showCreateFolderDialog = false
                    onDone(err)
                }
            }
        )
    }

    if (showMoveFolderDialog) {
        MoveToFolderDialog(
            folders = folders.map { it.name },
            onDismiss = { showMoveFolderDialog = false },
            onSelectFolder = { folder ->
                showMoveFolderDialog = false
                viewModel.moveItemsToFolder(selectedEntities, folder)
            }
        )
    }

    if (showNoteDialog) {
        HiddenNoteEditorDialog(
            existing = editingNote,
            onDismiss = { showNoteDialog = false },
            onSave = { title, body ->
                viewModel.saveHiddenNote(editingNote?.id ?: 0L, title, body)
                showNoteDialog = false
            }
        )
    }

    if (showFakePinDialog && !isDecoy) {
        FakePasswordQuickDialog(
            hasExistingFakePin = securityState.hasDecoyPin,
            requireCurrentPin = securityState.requireCurrentPinToChange,
            onDismiss = { showFakePinDialog = false },
            onSave = { currentPin, fakePin ->
                val err = viewModel.setOrChangeDecoyPin(currentPin, fakePin)
                if (err == null) showFakePinDialog = false
                err
            },
            onDisable = {
                viewModel.disableDecoyPin()
                showFakePinDialog = false
            }
        )
    }

    if (pendingImportKind != null) {
        val isVideoPick = pendingImportKind == "VIDEOS"
        ModalBottomSheet(onDismissRequest = { pendingImportKind = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isVideoPick) "Hide Videos (Copy & Delete)" else "Hide Photos (Copy & Delete)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Files are AES-256-GCM encrypted in CalcVault first, then the original is removed from MediaStore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val isVid = isVideoPick
                            pendingImportKind = null
                            if (isVid) onHideVideosFromGallery() else onHidePhotosFromGallery()
                        }
                        .testTag("pick_source_gallery_autodelete")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isVideoPick) Icons.Default.Videocam else Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("System Gallery & Folders (Auto-Delete)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Encrypts & triggers instant 1-tap deletion of Gallery / Google Photos local original",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val isVid = isVideoPick
                            pendingImportKind = null
                            if (isVid) onHideVideosFromPicker() else onHidePhotosFromPicker()
                        }
                        .testTag("pick_source_photo_picker")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Photos & Photo Picker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Browse cloud Google Photos & recent albums; removes local originals where OS allows",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (!confirmPermanentDeleteItems.isNullOrEmpty()) {
        val targets = confirmPermanentDeleteItems!!
        AlertDialog(
            onDismissRequest = { confirmPermanentDeleteItems = null },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Permanently Shred ${targets.size} Item(s)?") },
            text = { Text("This immediately overwrites and deletes the encrypted vault file(s). This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmPermanentDeleteItems = null
                        viewModel.deletePermanently(targets)
                    }
                ) { Text("Delete Forever") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPermanentDeleteItems = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LockedDocumentRow(
    item: VaultMediaEntity,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onExport: () -> Unit,
    onTrash: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .testTag("locked_file_row_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AmberPrimary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.fileExtensionLabel,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = AmberPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${item.album} · ${formatMbKb(item.sizeBytes)} · AES-256",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Default.Download, contentDescription = "Unlock and save file", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onTrash) {
                Icon(Icons.Default.Delete, contentDescription = "Move to trash", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun FolderStripRow(
    folders: List<VaultFolderEntity>,
    activeItems: List<VaultMediaEntity>,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    onCreateFolder: () -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            FolderChipCard(
                title = "All Folders",
                count = activeItems.size,
                selected = selectedFolder == null,
                onClick = { onSelectFolder(null) }
            )
        }
        items(folders, key = { it.name }) { folder ->
            val count = activeItems.count { it.album == folder.name }
            FolderChipCard(
                title = folder.name,
                count = count,
                selected = selectedFolder == folder.name,
                onClick = { onSelectFolder(folder.name) }
            )
        }
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .height(54.dp)
                    .clickable { onCreateFolder() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Create Folder", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun FolderChipCard(
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .height(54.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Text(
                    "$count items",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGridTile(
    item: VaultMediaEntity,
    selected: Boolean,
    inSelectionMode: Boolean,
    thumbPx: Int,
    cacheVersion: Int,
    viewModel: VaultViewModel,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    LaunchedEffect(item.encryptedFilePath, thumbPx, cacheVersion) {
        viewModel.loadDecryptedBitmap(item, maxDim = thumbPx)
    }
    val bitmap = remember(item.encryptedFilePath, thumbPx, cacheVersion) {
        viewModel.getCachedBitmap(item, maxDim = thumbPx)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                else Modifier
            )
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .testTag("vault_media_card_${item.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.cd_encrypted_media),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            item.isVideo -> Icons.Default.Videocam
                            item.isDocumentFile -> Icons.AutoMirrored.Filled.InsertDriveFile
                            else -> Icons.Default.Lock
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.isVideo) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleFilled,
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            if (inSelectionMode || selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaListRow(
    item: VaultMediaEntity,
    selected: Boolean,
    isTrash: Boolean,
    thumbPx: Int,
    cacheVersion: Int,
    viewModel: VaultViewModel,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onUnlockToGallery: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    LaunchedEffect(item.encryptedFilePath, thumbPx, cacheVersion) {
        viewModel.loadDecryptedBitmap(item, maxDim = thumbPx)
    }
    val bitmap = remember(item.encryptedFilePath, thumbPx, cacheVersion) {
        viewModel.getCachedBitmap(item, maxDim = thumbPx)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when {
                            item.isVideo -> Icons.Default.Videocam
                            item.isDocumentFile -> Icons.AutoMirrored.Filled.InsertDriveFile
                            else -> Icons.Default.Lock
                        },
                        contentDescription = null
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${item.album} · ${formatMbKb(item.sizeBytes)} · v${item.keyVersion}",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isTrash) {
                IconButton(onClick = onRestore) {
                    Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = MaterialTheme.colorScheme.tertiary)
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(Icons.Default.DeleteForever, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(onClick = onUnlockToGallery) {
                    Icon(Icons.Default.LockOpen, contentDescription = "Unlock item", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun DashboardEmptyCard(
    category: VaultCategory,
    folderName: String?,
    isDecoy: Boolean,
    onPickAction: () -> Unit,
    onCreateFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_vault_empty_1797768371567),
            contentDescription = "Encrypted vault illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .widthIn(max = 300.dp)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = when (category) {
                VaultCategory.TRASH -> "Recycle Bin is empty"
                VaultCategory.VIDEOS -> "No hidden videos yet"
                VaultCategory.FILES -> "No locked files yet"
                VaultCategory.FOLDERS -> if (folderName != null) "Folder '$folderName' is empty" else "No media in folders yet"
                else -> if (isDecoy) "No saved photos yet" else "No hidden photos yet"
            },
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when (category) {
                VaultCategory.FILES -> "Lock PDFs, documents, ZIP archives, audio, or any file with AES-256-GCM encryption."
                VaultCategory.VIDEOS -> "Select videos from your phone to encrypt and hide safely inside this vault."
                else -> "Tap below or the + button to encrypt and hide items securely on your device."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 360.dp)
        )
        if (category != VaultCategory.TRASH) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickAction, modifier = Modifier.testTag("empty_lock_media_button")) {
                    Icon(
                        imageVector = if (category == VaultCategory.FILES) Icons.AutoMirrored.Filled.InsertDriveFile
                        else Icons.Default.AddPhotoAlternate,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        when (category) {
                            VaultCategory.FILES -> "Lock Files"
                            VaultCategory.VIDEOS -> "Hide Videos"
                            else -> "Hide Photos"
                        }
                    )
                }
                if (category == VaultCategory.FOLDERS) {
                    OutlinedButton(onClick = onCreateFolder) {
                        Text("New Folder")
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenNotesList(
    notes: List<HiddenNoteEntity>,
    onEdit: (HiddenNoteEntity) -> Unit,
    onDelete: (HiddenNoteEntity) -> Unit,
    onCreateNew: () -> Unit
) {
    if (notes.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.Note, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(12.dp))
            Text("No Hidden Notes", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Store private passwords, recovery codes, or personal notes isolated inside this vault.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp).widthIn(max = 340.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(onClick = onCreateNew) { Text("Create Hidden Note") }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(notes, key = { it.id }) { note ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(note) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                note.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDelete(note) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete note", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String, (String?) -> Unit) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
        title = { Text("Create Private Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40); error = null },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_folder_name_input")
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name) { error = it } },
                modifier = Modifier.testTag("confirm_create_folder_button")
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MoveToFolderDialog(
    folders: List<String>,
    onDismiss: () -> Unit,
    onSelectFolder: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Folder") },
        text = {
            LazyColumn(
                modifier = Modifier.height(220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(folders) { folder ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectFolder(folder) }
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
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun HiddenNoteEditorDialog(
    existing: HiddenNoteEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var body by remember { mutableStateOf(existing?.body ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Hidden Note" else "Edit Hidden Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(2000) },
                    label = { Text("Encrypted content") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, body) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FakePasswordQuickDialog(
    hasExistingFakePin: Boolean,
    requireCurrentPin: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> String?,
    onDisable: () -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var fakePin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = AmberPrimary) },
        title = { Text(if (hasExistingFakePin) "Manage Fake Password" else "Set Fake Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "When entered on the Calculator followed by '=', this PIN opens an isolated empty/sample vault with zero hint of your real vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (requireCurrentPin) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it.filter(Char::isDigit).take(12); error = null },
                        label = { Text("Current Primary PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth().testTag("fake_pin_current_input")
                    )
                }
                OutlinedTextField(
                    value = fakePin,
                    onValueChange = { fakePin = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("Fake / Decoy PIN (4–12 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("fake_pin_new_input")
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("Confirm Fake PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("fake_pin_confirm_input")
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (hasExistingFakePin) {
                    TextButton(
                        onClick = onDisable,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Disable Fake Password", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = if (fakePin != confirmPin) "Fake PINs do not match"
                    else onSave(currentPin, fakePin)
                },
                modifier = Modifier.testTag("fake_pin_save_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SettingsPinGateScreen(
    showFakeCrash: Boolean,
    onDismissFakeCrash: () -> Unit,
    onVerified: (String) -> Boolean,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_gate_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Re-enter your current vault PIN to access Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(12); error = null },
                        label = { Text("Access PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_gate_pin_input")
                    )
                    if (error != null) {
                        Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Back") }
                        Button(
                            onClick = {
                                if (!onVerified(pin)) {
                                    error = "Incorrect PIN"
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_gate_unlock_button")
                        ) { Text("Unlock") }
                    }
                }
            }
        }
    }

    if (showFakeCrash) {
        AlertDialog(
            onDismissRequest = onDismissFakeCrash,
            title = { Text("Calculator keeps stopping") },
            text = { Text("An unexpected arithmetic buffer fault occurred.") },
            confirmButton = {
                TextButton(onClick = {
                    onDismissFakeCrash()
                    onBack()
                }) { Text("Close app") }
            }
        )
    }
}

private fun formatMbKb(bytes: Long): String {
    return if (bytes >= 1024L * 1024L) {
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    } else {
        "${(bytes / 1024L).coerceAtLeast(if (bytes > 0) 1 else 0)} KB"
    }
}
