package com.example.ui.master

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import com.example.R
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.local.CompanionMediaEntity
import com.example.core.data.local.PairedDeviceEntity
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Full-screen zoomable, pannable, and swipeable Master Vault lightbox viewer for any locked
 * item across linked devices. Respects the metadata + thumbnail preview policy for videos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterLightboxScreen(
    device: PairedDeviceEntity,
    items: List<CompanionMediaEntity>,
    initialItemId: Long,
    thumbVersion: Int,
    originalPhotoStatus: Map<String, String> = emptyMap(),
    loadLightboxBitmap: (CompanionMediaEntity) -> Unit,
    getCachedLightboxBitmap: (CompanionMediaEntity) -> Bitmap?,
    onRequestOriginal: (CompanionMediaEntity) -> Unit = {},
    onClose: () -> Unit,
    onUnlock: (CompanionMediaEntity) -> Unit,
    onMove: (CompanionMediaEntity) -> Unit,
    onDelete: (CompanionMediaEntity) -> Unit
) {
    BackHandler { onClose() }

    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val startIdx = items.indexOfFirst { it.id == initialItemId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { items.size })
    val currentItem = items[pagerState.currentPage]
    val scope = rememberCoroutineScope()
    val hasOriginalFile = !currentItem.isVideo && currentItem.encryptedBackupPath.isNotBlank() &&
        java.io.File(currentItem.encryptedBackupPath).exists()
    val fetchState = originalPhotoStatus["${currentItem.deviceId}::${currentItem.remoteSyncId}"].orEmpty()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.78f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("master_lightbox_close")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text(currentItem.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${device.deviceName} · ${currentItem.folderName} · ${pagerState.currentPage + 1}/${items.size}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (!currentItem.isVideo) {
                        when {
                            hasOriginalFile -> {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF14532D),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.HighQuality,
                                            contentDescription = null,
                                            tint = Color(0xFFBBF7D0),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Original HD",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFBBF7D0)
                                        )
                                    }
                                }
                            }
                            fetchState == "FETCHING" -> {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "Loading HD...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            else -> {
                                TextButton(
                                    onClick = { onRequestOriginal(currentItem) },
                                    modifier = Modifier.testTag("master_lightbox_load_original")
                                ) {
                                    Icon(
                                        Icons.Default.HighQuality,
                                        contentDescription = "Load Original Photo",
                                        tint = Color(0xFF93C5FD),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Load HD",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF93C5FD)
                                    )
                                }
                            }
                        }
                    }
                    if (currentItem.deletedLocally) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text(
                                text = "Deleted Locally",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar(
                containerColor = Color.Black.copy(alpha = 0.88f),
                contentColor = Color.White,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        onUnlock(currentItem)
                        onClose()
                    }) {
                        Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Unlock", color = Color.White)
                    }
                    TextButton(onClick = { onMove(currentItem) }) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Move", color = Color.White)
                    }
                    IconButton(onClick = {
                        onDelete(currentItem)
                        if (items.size <= 1) onClose()
                    }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Shred from Master Vault",
                            tint = Color(0xFFFCA5A5)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("master_lightbox_viewer")
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                LaunchedEffect(item.id, item.encryptedBackupPath, item.thumbnailPreviewPath, thumbVersion) {
                    loadLightboxBitmap(item)
                }
                val bitmap = remember(item.id, item.encryptedBackupPath, item.thumbnailPreviewPath, thumbVersion) {
                    getCachedLightboxBitmap(item)
                }

                ZoomableMasterItemPage(
                    item = item,
                    bitmap = bitmap
                )
            }

            if (pagerState.currentPage > 0) {
                IconButton(
                    onClick = {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .testTag("master_lightbox_prev")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.NavigateBefore,
                        contentDescription = "Previous item",
                        tint = Color.White
                    )
                }
            }

            if (pagerState.currentPage < items.size - 1) {
                IconButton(
                    onClick = {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .testTag("master_lightbox_next")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.NavigateNext,
                        contentDescription = "Next item",
                        tint = Color.White
                    )
                }
            }

            val unavailableReason = fetchState.removePrefix("UNAVAILABLE:")
            if (!currentItem.isVideo && !hasOriginalFile && fetchState.startsWith("UNAVAILABLE:") && unavailableReason.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(
                        text = "Preview (256px) · $unavailableReason",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableMasterItemPage(
    item: CompanionMediaEntity,
    bitmap: Bitmap?
) {
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1.15f) 1f else 2.4f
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
        val imageModifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y
            )

        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = imageModifier
            )
        } else {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (item.isVideo) Icons.Default.VideocamOff else Icons.Default.Photo,
                    contentDescription = item.title,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(64.dp)
                )
                Text(
                    text = if (item.isVideo) "Encrypted Video · Preview unavailable" else "No thumbnail preview synced yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }

        if (item.isVideo) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.VideocamOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Video Frame Preview · Raw stream disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}
