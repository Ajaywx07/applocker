package com.example.ui.vault

import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.data.local.VaultMediaEntity
import com.example.core.security.InMemoryMediaDataSource
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    viewModel: VaultViewModel,
    initialItemId: Long
) {
    BackHandler { viewModel.closeViewer() }

    val activeItems by viewModel.activeMedia.collectAsStateWithLifecycle()
    val trashedItems by viewModel.trashedMedia.collectAsStateWithLifecycle()
    val category by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val folderFilter by viewModel.selectedFolderFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val cacheVersion by viewModel.bitmapCacheVersion.collectAsStateWithLifecycle()

    val mediaList = remember(activeItems, trashedItems, category, folderFilter, searchQuery) {
        val base = when (category) {
            VaultCategory.TRASH -> trashedItems.filter { !it.isDocumentFile }
            VaultCategory.VIDEOS -> activeItems.filter { it.isVideo }
            VaultCategory.ALL_PHOTOS -> activeItems.filter { it.isImageFile }
            VaultCategory.FOLDERS -> activeItems
                .filter { !it.isDocumentFile }
                .filter { folderFilter == null || it.album == folderFilter }
            else -> activeItems.filter { !it.isDocumentFile }
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) base
        else base.filter { it.title.contains(q, ignoreCase = true) || it.album.contains(q, ignoreCase = true) }
    }

    if (mediaList.isEmpty()) {
        LaunchedEffect(Unit) { viewModel.closeViewer() }
        return
    }

    val startIdx = mediaList.indexOfFirst { it.id == initialItemId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { mediaList.size })
    val safePage = pagerState.currentPage.coerceIn(0, mediaList.lastIndex)
    val currentItem = mediaList[safePage]
    val scope = rememberCoroutineScope()

    var confirmTrash by remember { mutableStateOf(false) }
    var showMoveFolder by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.72f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = { viewModel.closeViewer() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text(currentItem.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${currentItem.album} · ${pagerState.currentPage + 1}/${mediaList.size} · In-RAM only",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar(
                containerColor = Color.Black.copy(alpha = 0.85f),
                contentColor = Color.White,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        viewModel.unlockAndRestoreToGallery(
                            items = listOf(currentItem),
                            onViewerClosed = mediaList.size <= 1
                        )
                    }) {
                        Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Unlock to Gallery", color = Color.White)
                    }
                    TextButton(onClick = { showMoveFolder = true }) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Move", color = Color.White)
                    }
                    IconButton(onClick = { confirmTrash = true }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = Color(0xFFFCA5A5))
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("vault_media_pager")
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = mediaList[page]
                if (item.isVideo) {
                    InMemoryVideoPlayerPage(
                        item = item,
                        viewModel = viewModel
                    )
                } else {
                    ZoomablePhotoPage(
                        item = item,
                        cacheVersion = cacheVersion,
                        viewModel = viewModel
                    )
                }
            }

            if (safePage > 0) {
                IconButton(
                    onClick = {
                        scope.launch { pagerState.animateScrollToPage(safePage - 1) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .testTag("vault_viewer_prev")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.NavigateBefore,
                        contentDescription = "Previous photo",
                        tint = Color.White
                    )
                }
            }

            if (safePage < mediaList.lastIndex) {
                IconButton(
                    onClick = {
                        scope.launch { pagerState.animateScrollToPage(safePage + 1) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .testTag("vault_viewer_next")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.NavigateNext,
                        contentDescription = "Next photo",
                        tint = Color.White
                    )
                }
            }
        }
    }

    if (confirmTrash) {
        AlertDialog(
            onDismissRequest = { confirmTrash = false },
            title = { Text("Remove Media?") },
            text = { Text("Move '${currentItem.title}' to Recycle Bin or permanently shred it now.") },
            confirmButton = {
                Button(onClick = {
                    confirmTrash = false
                    viewModel.moveToTrash(listOf(currentItem), closeViewerAfter = mediaList.size <= 1)
                }) { Text("Move to Trash") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { confirmTrash = false }) { Text("Cancel") }
                    TextButton(onClick = {
                        confirmTrash = false
                        viewModel.deletePermanently(listOf(currentItem), closeViewerAfter = mediaList.size <= 1)
                    }) { Text("Shred Forever", color = Color(0xFFEF4444)) }
                }
            }
        )
    }

    if (showMoveFolder) {
        MoveToFolderDialog(
            folders = folders.map { it.name },
            onDismiss = { showMoveFolder = false },
            onSelectFolder = { folder ->
                showMoveFolder = false
                viewModel.moveItemsToFolder(listOf(currentItem), folder)
            }
        )
    }
}

@Composable
private fun ZoomablePhotoPage(
    item: VaultMediaEntity,
    cacheVersion: Int,
    viewModel: VaultViewModel
) {
    LaunchedEffect(item.encryptedFilePath, cacheVersion) {
        viewModel.loadDecryptedBitmap(item, maxDim = 2400)
    }
    val bitmap = remember(item.encryptedFilePath, cacheVersion) {
        viewModel.getCachedBitmap(item, maxDim = 2400)
    }

    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1.15f) 1f else 2.2f
                        if (scale <= 1.05f) offset = Offset.Zero
                    }
                )
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val pointerCount = event.changes.count { it.pressed }
                            val isPinching = pointerCount > 1 || abs(zoomChange - 1f) > 0.01f
                            val isZoomedIn = scale > 1.02f
                            if (isPinching || isZoomedIn) {
                                val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1.02f) {
                                    Offset(
                                        x = (offset.x + panChange.x).coerceIn(-1200f, 1200f),
                                        y = (offset.y + panChange.y).coerceIn(-1200f, 1200f)
                                    )
                                } else {
                                    Offset.Zero
                                }
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

@Composable
private fun InMemoryVideoPlayerPage(
    item: VaultMediaEntity,
    viewModel: VaultViewModel
) {
    var videoBytes by remember(item.id) { mutableStateOf<ByteArray?>(null) }
    var isPlaying by remember(item.id) { mutableStateOf(false) }
    var playerRef by remember(item.id) { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(item.id) {
        videoBytes = viewModel.decryptVideoBytes(item)
    }

    DisposableEffect(item.id) {
        onDispose {
            runCatching { playerRef?.release() }
            playerRef = null
            videoBytes?.fill(0)
            videoBytes = null
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val bytes = videoBytes
        if (bytes != null) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                runCatching {
                                    val mp = MediaPlayer()
                                    mp.setDataSource(InMemoryMediaDataSource(bytes))
                                    mp.setDisplay(holder)
                                    mp.isLooping = true
                                    mp.setOnPreparedListener {
                                        it.start()
                                        isPlaying = true
                                    }
                                    mp.prepareAsync()
                                    playerRef = mp
                                }
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                runCatching { playerRef?.release() }
                                playerRef = null
                            }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            IconButton(
                onClick = {
                    val mp = playerRef ?: return@IconButton
                    if (mp.isPlaying) {
                        mp.pause()
                        isPlaying = false
                    } else {
                        mp.start()
                        isPlaying = true
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause video" else "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        } else {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
        }
    }
}
