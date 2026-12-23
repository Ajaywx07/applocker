package com.example.core.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Base64
import com.example.core.data.local.VaultDatabaseSwitcher
import com.example.core.security.SecurityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class RelayConnectionStatus(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting WS"),
    RECONNECTING("Auto-Reconnecting"),
    CONNECTED_WS("WebSocket Live"),
    LOCAL_BRIDGE_READY("Relay Bridge Ready"),
    ERROR("Relay Error")
}

enum class RelayCommandType {
    FETCH_METADATA_AND_THUMBS,
    PUSH_ENCRYPTED_COPY_METADATA,
    PUSH_ORIGINAL_PHOTO_CHUNK,
    REQUEST_ORIGINAL_PHOTO,
    MARK_DELETED_LOCALLY,
    REMOTE_LOCK_MEDIA,
    REMOTE_UNLOCK_MEDIA,
    SET_MASTER_RETENTION_POLICY,
    RAW_VIDEO_STREAM
}

data class RelayMediaMetadata(
    val remoteSyncId: String,
    val deviceId: String,
    val title: String,
    val folderName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val deletedLocally: Boolean,
    val deletedLocallyAtMs: Long?,
    val thumbnailBase64Preview: String,
    val rawStreamBlocked: Boolean = true
)

sealed interface RelaySyncSignal {
    data class Reconnected(val endpointUrl: String) : RelaySyncSignal
    data class IncomingRemoteUpdate(val rawPayload: String) : RelaySyncSignal
}

data class RelayState(
    val status: RelayConnectionStatus = RelayConnectionStatus.LOCAL_BRIDGE_READY,
    val endpointUrl: String = SecurityPreferences.DEFAULT_RELAY_WS_URL,
    val lastCommandSummary: String = "Auto-sync ready · Metadata & thumbnails + HD photos",
    val lastMetadataCount: Int = 0,
    val lastTransferredBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val reconnectAttempt: Int = 0,
    val isNetworkAvailable: Boolean = true,
    val rawVideoStreamingBlocked: Boolean = true
)

/**
 * Enforces the Master Mode relay transfer rule:
 * - Raw video streaming is strictly rejected at all times.
 * - Metadata sync & thumbnail frames stay capped at <= 64 KB.
 * - Still photos (`isVideo == false`) may additionally transfer bounded chunks for Original HD viewing.
 */
object RelayTransferPolicy {
    const val ALLOW_RAW_VIDEO_STREAMING = false
    const val MAX_THUMBNAIL_BYTES = 65_536
    const val MAX_PHOTO_CHUNK_BYTES = 512 * 1024
    const val ORIGINAL_CHUNK_RAW_BYTES = 192 * 1024
    const val MAX_ORIGINAL_PHOTO_BYTES = 20 * 1024 * 1024

    fun validateCommandAndPayload(
        commandType: RelayCommandType,
        isVideo: Boolean,
        thumbnailBytesSize: Int,
        requestsRawStream: Boolean = false
    ): Result<Unit> {
        if (commandType == RelayCommandType.RAW_VIDEO_STREAM || requestsRawStream) {
            return Result.failure(
                SecurityException("Raw video streaming over relay is blocked. Metadata and thumbnail previews only.")
            )
        }
        if (commandType == RelayCommandType.PUSH_ORIGINAL_PHOTO_CHUNK ||
            commandType == RelayCommandType.REQUEST_ORIGINAL_PHOTO
        ) {
            if (isVideo) {
                return Result.failure(
                    SecurityException("Original transfer over relay is restricted to still photos only (videos remain thumbnail-only).")
                )
            }
            if (thumbnailBytesSize < 0 || thumbnailBytesSize > MAX_PHOTO_CHUNK_BYTES) {
                return Result.failure(
                    IllegalArgumentException("Relay photo chunk ($thumbnailBytesSize B) exceeds $MAX_PHOTO_CHUNK_BYTES B cap.")
                )
            }
            return Result.success(Unit)
        }
        if (thumbnailBytesSize < 0 || thumbnailBytesSize > MAX_THUMBNAIL_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "Relay thumbnail payload ($thumbnailBytesSize B) exceeds $MAX_THUMBNAIL_BYTES B cap" +
                        if (isVideo) " (video streams must remain thumbnail-only)." else "."
                )
            )
        }
        return Result.success(Unit)
    }
}

/**
 * Real-time WebSocket relay client with exponential-backoff auto-reconnect,
 * Android ConnectivityManager network observer, and automatic metadata + original photo sync triggers.
 */
class VaultRelayClient(
    private val context: Context? = null,
    private val databaseSwitcher: VaultDatabaseSwitcher,
    private val securityPreferences: SecurityPreferences,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var autoReconnectEnabled: Boolean = true
    private var reconnectAttempts: Int = 0
    private var networkCallbackRegistered: Boolean = false

    private val _relayState = MutableStateFlow(
        RelayState(
            status = RelayConnectionStatus.LOCAL_BRIDGE_READY,
            endpointUrl = securityPreferences.state.value.relayServerUrl
        )
    )
    val relayState: StateFlow<RelayState> = _relayState.asStateFlow()

    private val _signals = MutableSharedFlow<RelaySyncSignal>(extraBufferCapacity = 256)
    val signals: SharedFlow<RelaySyncSignal> = _signals.asSharedFlow()

    fun startAutoSyncLifecycle() {
        registerNetworkObserverIfPossible()
        connect(securityPreferences.state.value.relayServerUrl)
    }

    fun isNetworkOnline(): Boolean {
        val appCtx = context?.applicationContext ?: return true
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork)
        if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return true
        }
        @Suppress("DEPRECATION")
        return cm.activeNetworkInfo?.isConnected == true
    }

    fun hasLiveRemoteTransport(): Boolean =
        activeWebSocket != null || _relayState.value.status == RelayConnectionStatus.CONNECTED_WS

    fun connect(
        endpointUrl: String = securityPreferences.state.value.relayServerUrl,
        roomKey: String? = null
    ) {
        val cleaned = SecurityPreferences.normalizeRelayUrl(endpointUrl)
        securityPreferences.setRelayServerUrl(cleaned)
        if (!roomKey.isNullOrBlank()) {
            securityPreferences.setRelayRoomKey(roomKey)
        }
        val activeRoomKey = securityPreferences.state.value.relayRoomKey
        autoReconnectEnabled = true
        reconnectJob?.cancel()
        closeSocketOnly()

        if (!cleaned.startsWith("ws://") && !cleaned.startsWith("wss://")) {
            _relayState.value = _relayState.value.copy(
                status = RelayConnectionStatus.ERROR,
                endpointUrl = cleaned,
                lastCommandSummary = "Invalid relay URL (must start with wss:// or ws://)",
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        val networkOnline = isNetworkOnline()
        if (cleaned == SecurityPreferences.LEGACY_BRIDGE_WS_URL) {
            reconnectAttempts = 0
            _relayState.value = _relayState.value.copy(
                status = if (networkOnline) RelayConnectionStatus.LOCAL_BRIDGE_READY else RelayConnectionStatus.RECONNECTING,
                endpointUrl = cleaned,
                reconnectAttempt = 0,
                isNetworkAvailable = networkOnline,
                lastCommandSummary = if (networkOnline) {
                    "Local bridge active · Using internal relay mode"
                } else {
                    "Offline · Changes queued for automatic retry"
                },
                lastUpdatedMs = System.currentTimeMillis()
            )
            if (networkOnline) {
                _signals.tryEmit(RelaySyncSignal.Reconnected(cleaned))
            }
            return
        }

        _relayState.value = _relayState.value.copy(
            status = if (reconnectAttempts > 0) RelayConnectionStatus.RECONNECTING else RelayConnectionStatus.CONNECTING,
            endpointUrl = cleaned,
            reconnectAttempt = reconnectAttempts,
            isNetworkAvailable = networkOnline,
            lastCommandSummary = "Connecting WS to $cleaned...",
            lastUpdatedMs = System.currentTimeMillis()
        )

        val deviceId = securityPreferences.state.value.deviceId.ifBlank { "master_client" }
        val deviceName = securityPreferences.state.value.deviceDisplayName.ifBlank { "Android Device" }
        val request = Request.Builder()
            .url(cleaned)
            .header("X-CalcVault-Device-Id", deviceId)
            .header("X-CalcVault-Device-Name", deviceName)
            .header("X-CalcVault-Room-Key", activeRoomKey)
            .header("X-CalcVault-Metadata-Only", "true")
            .build()

        activeWebSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectAttempts = 0
                    _relayState.value = _relayState.value.copy(
                        status = RelayConnectionStatus.CONNECTED_WS,
                        endpointUrl = cleaned,
                        reconnectAttempt = 0,
                        isNetworkAvailable = true,
                        lastCommandSummary = "Live WebSocket connected (Room: $activeRoomKey)",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                    val deviceModel = "${securityPreferences.state.value.deviceDisplayName.ifBlank { "Android Device" }} (Android ${Build.VERSION.RELEASE})"
                    // Immediately announce presence & subscribe for room catch-up snapshot
                    val hello = JSONObject().apply {
                        put("type", "SUBSCRIBE_DEVICE_VAULT")
                        put("roomKey", activeRoomKey)
                        put("deviceId", deviceId)
                        put("deviceName", deviceName)
                        put("modelName", deviceModel)
                        put("metadataOnly", true)
                        put("allowRawVideoStream", false)
                    }.toString()
                    webSocket.send(hello)
                    _signals.tryEmit(RelaySyncSignal.Reconnected(cleaned))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleIncomingRelayMessage(text)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    activeWebSocket = null
                    scheduleAutoReconnect(cleaned, t.message)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    activeWebSocket = null
                    if (autoReconnectEnabled && code != 1000) {
                        scheduleAutoReconnect(cleaned, "WS closed $code")
                    } else {
                        _relayState.value = _relayState.value.copy(
                            status = RelayConnectionStatus.DISCONNECTED,
                            endpointUrl = cleaned,
                            lastCommandSummary = "WebSocket closed ($code)",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    }
                }
            }
        )
    }

    private fun scheduleAutoReconnect(endpointUrl: String, errorMsg: String?) {
        if (!autoReconnectEnabled) return
        reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(8)
        val backoffMs = (1000L shl (reconnectAttempts - 1).coerceAtMost(4)).coerceAtMost(30_000L)
        val netOnline = isNetworkOnline()
        _relayState.value = _relayState.value.copy(
            status = RelayConnectionStatus.RECONNECTING,
            endpointUrl = endpointUrl,
            reconnectAttempt = reconnectAttempts,
            isNetworkAvailable = netOnline,
            lastCommandSummary = "Auto-reconnecting WS (#$reconnectAttempts in ${backoffMs / 1000}s) · ${errorMsg?.take(28) ?: "retry"}",
            lastUpdatedMs = System.currentTimeMillis()
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (autoReconnectEnabled) {
                connect(endpointUrl)
            }
        }
    }

    private fun registerNetworkObserverIfPossible() {
        if (networkCallbackRegistered) return
        val appCtx = context?.applicationContext ?: return
        runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        _relayState.value = _relayState.value.copy(isNetworkAvailable = true)
                        if (autoReconnectEnabled && activeWebSocket == null) {
                            reconnectAttempts = 0
                            connect(securityPreferences.state.value.relayServerUrl)
                        } else {
                            _signals.tryEmit(RelaySyncSignal.Reconnected(securityPreferences.state.value.relayServerUrl))
                        }
                    }

                    override fun onLost(network: Network) {
                        _relayState.value = _relayState.value.copy(
                            isNetworkAvailable = false,
                            status = RelayConnectionStatus.RECONNECTING,
                            lastCommandSummary = "Network lost · Offline retry queue active",
                            lastUpdatedMs = System.currentTimeMillis()
                        )
                    }
                }
            )
            networkCallbackRegistered = true
        }
    }

    private fun closeSocketOnly() {
        activeWebSocket?.close(1000, "Replacing WebSocket")
        activeWebSocket = null
    }

    fun disconnect(resetState: Boolean = true) {
        autoReconnectEnabled = false
        reconnectJob?.cancel()
        closeSocketOnly()
        if (resetState) {
            _relayState.value = _relayState.value.copy(
                status = RelayConnectionStatus.DISCONNECTED,
                lastCommandSummary = "Relay disconnected",
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun fetchMetadataAndThumbnailsForDevice(
        deviceId: String,
        thumbnailBytesLookup: suspend (String) -> ByteArray? = { null }
    ): Result<List<RelayMediaMetadata>> = withContext(Dispatchers.IO) {
        val policyCheck = RelayTransferPolicy.validateCommandAndPayload(
            commandType = RelayCommandType.FETCH_METADATA_AND_THUMBS,
            isVideo = false,
            thumbnailBytesSize = 0,
            requestsRawStream = false
        )
        if (policyCheck.isFailure) {
            return@withContext Result.failure(policyCheck.exceptionOrNull()!!)
        }

        val commandFrame = JSONObject().apply {
            put("type", RelayCommandType.FETCH_METADATA_AND_THUMBS.name)
            put("targetDeviceId", deviceId)
            put("metadataOnly", true)
            put("allowRawVideoStream", RelayTransferPolicy.ALLOW_RAW_VIDEO_STREAMING)
            put("maxThumbnailBytes", RelayTransferPolicy.MAX_THUMBNAIL_BYTES)
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        activeWebSocket?.send(commandFrame)

        val entities = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            .getCompanionMediaForDeviceSnapshot(deviceId)

        var transferredBytes = 0L
        val metadataItems = ArrayList<RelayMediaMetadata>(entities.size)
        val jsonArray = JSONArray()

        for (entity in entities) {
            val thumbBytes = if (entity.thumbnailPreviewPath.isNotBlank()) {
                thumbnailBytesLookup(entity.thumbnailPreviewPath)
            } else {
                null
            }
            val boundedThumb = if (thumbBytes != null && thumbBytes.size > RelayTransferPolicy.MAX_THUMBNAIL_BYTES) {
                thumbBytes.copyOf(RelayTransferPolicy.MAX_THUMBNAIL_BYTES)
            } else {
                thumbBytes
            }
            val thumbSize = boundedThumb?.size ?: 0
            val itemCheck = RelayTransferPolicy.validateCommandAndPayload(
                commandType = RelayCommandType.FETCH_METADATA_AND_THUMBS,
                isVideo = entity.isVideo,
                thumbnailBytesSize = thumbSize,
                requestsRawStream = false
            )
            if (itemCheck.isFailure) {
                return@withContext Result.failure(itemCheck.exceptionOrNull()!!)
            }

            val base64Thumb = boundedThumb?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: ""
            transferredBytes += thumbSize.toLong() + entity.title.length + 128L

            val meta = RelayMediaMetadata(
                remoteSyncId = entity.remoteSyncId.ifBlank { "comp_${entity.id}" },
                deviceId = entity.deviceId,
                title = entity.title,
                folderName = entity.folderName,
                mimeType = entity.mimeType,
                isVideo = entity.isVideo,
                sizeBytes = entity.sizeBytes,
                deletedLocally = entity.deletedLocally,
                deletedLocallyAtMs = entity.deletedLocallyAtMs,
                thumbnailBase64Preview = base64Thumb,
                rawStreamBlocked = true
            )
            metadataItems.add(meta)

            jsonArray.put(
                JSONObject().apply {
                    put("remoteSyncId", meta.remoteSyncId)
                    put("title", meta.title)
                    put("folderName", meta.folderName)
                    put("mimeType", meta.mimeType)
                    put("isVideo", meta.isVideo)
                    put("sizeBytes", meta.sizeBytes)
                    put("deletedLocally", meta.deletedLocally)
                    put("rawStreamBlocked", true)
                    put("thumbBytes", thumbSize)
                }
            )
        }

        val responseEnvelope = JSONObject().apply {
            put("type", "METADATA_BATCH_RESPONSE")
            put("deviceId", deviceId)
            put("count", metadataItems.size)
            put("items", jsonArray)
        }.toString()
        activeWebSocket?.send(responseEnvelope)

        val now = System.currentTimeMillis()
        securityPreferences.recordRelaySync(now)
        _relayState.value = _relayState.value.copy(
            lastCommandSummary = "Auto-synced ${metadataItems.size} metadata+thumb preview(s) (${transferredBytes / 1024} KB · raw video blocked)",
            lastMetadataCount = metadataItems.size,
            lastTransferredBytes = transferredBytes,
            lastUpdatedMs = now,
            rawVideoStreamingBlocked = true
        )
        Result.success(metadataItems)
    }

    fun publishMetadataFrame(
        commandType: RelayCommandType,
        deviceId: String,
        remoteSyncId: String,
        title: String,
        isVideo: Boolean,
        thumbnailBytes: ByteArray? = null,
        deletedLocally: Boolean = false
    ): Result<Boolean> {
        val thumbSize = thumbnailBytes?.size ?: 0
        val policyCheck = RelayTransferPolicy.validateCommandAndPayload(
            commandType = commandType,
            isVideo = isVideo,
            thumbnailBytesSize = thumbSize,
            requestsRawStream = false
        )
        if (policyCheck.isFailure) {
            return Result.failure(policyCheck.exceptionOrNull()!!)
        }

        val payloadJson = JSONObject().apply {
            put("type", commandType.name)
            put("roomKey", securityPreferences.state.value.relayRoomKey)
            put("deviceId", deviceId)
            put("deviceName", securityPreferences.state.value.deviceDisplayName.ifBlank { "Android Device" })
            put("modelName", "${securityPreferences.state.value.deviceDisplayName.ifBlank { "Android Device" }} (Android ${Build.VERSION.RELEASE})")
            put("remoteSyncId", remoteSyncId)
            put("title", title)
            put("isVideo", isVideo)
            put("deletedLocally", deletedLocally)
            put("allowRawVideoStream", false)
            if (thumbnailBytes != null) {
                put("thumbnailBase64", Base64.encodeToString(thumbnailBytes, Base64.NO_WRAP))
            }
            put("timestampMs", System.currentTimeMillis())
        }.toString()

        val sentOverWs = activeWebSocket?.send(payloadJson) == true
        val now = System.currentTimeMillis()
        securityPreferences.recordRelaySync(now)
        _relayState.value = _relayState.value.copy(
            lastCommandSummary = "${commandType.name}: '$title' (${thumbSize / 1024} KB preview)",
            lastTransferredBytes = _relayState.value.lastTransferredBytes + payloadJson.length,
            lastUpdatedMs = now
        )
        return Result.success(sentOverWs)
    }

    fun sendRemoveDeviceFromRelay(targetDeviceId: String): Boolean {
        val frame = JSONObject().apply {
            put("type", "REMOVE_DEVICE")
            put("roomKey", securityPreferences.state.value.relayRoomKey)
            put("deviceId", targetDeviceId)
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        return activeWebSocket?.send(frame) == true
    }

    fun sendPurgeStaleDevicesFromRelay(): Boolean {
        val frame = JSONObject().apply {
            put("type", "PURGE_STALE_DEVICES")
            put("roomKey", securityPreferences.state.value.relayRoomKey)
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        return activeWebSocket?.send(frame) == true
    }

    fun publishOriginalPhoto(
        deviceId: String,
        remoteSyncId: String,
        title: String,
        mimeType: String,
        rawPhotoBytes: ByteArray
    ): Result<Boolean> {
        if (rawPhotoBytes.isEmpty()) return Result.success(false)
        if (rawPhotoBytes.size > RelayTransferPolicy.MAX_ORIGINAL_PHOTO_BYTES) {
            return Result.failure(
                IllegalArgumentException("Photo exceeds ${RelayTransferPolicy.MAX_ORIGINAL_PHOTO_BYTES / (1024 * 1024)} MB relay cap.")
            )
        }
        val socket = activeWebSocket ?: return Result.success(false)
        val chunkSize = RelayTransferPolicy.ORIGINAL_CHUNK_RAW_BYTES
        val totalChunks = ((rawPhotoBytes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        val transferId = "tx_${System.currentTimeMillis()}_${remoteSyncId.take(8)}"
        val roomKey = securityPreferences.state.value.relayRoomKey

        var allSent = true
        for (chunkIndex in 0 until totalChunks) {
            val start = chunkIndex * chunkSize
            val end = minOf(rawPhotoBytes.size, start + chunkSize)
            val slice = rawPhotoBytes.copyOfRange(start, end)
            val check = RelayTransferPolicy.validateCommandAndPayload(
                commandType = RelayCommandType.PUSH_ORIGINAL_PHOTO_CHUNK,
                isVideo = false,
                thumbnailBytesSize = slice.size,
                requestsRawStream = false
            )
            if (check.isFailure) {
                return Result.failure(check.exceptionOrNull()!!)
            }
            val frame = JSONObject().apply {
                put("type", RelayCommandType.PUSH_ORIGINAL_PHOTO_CHUNK.name)
                put("roomKey", roomKey)
                put("deviceId", deviceId)
                put("remoteSyncId", remoteSyncId)
                put("transferId", transferId)
                put("chunkIndex", chunkIndex)
                put("totalChunks", totalChunks)
                put("totalBytes", rawPhotoBytes.size)
                put("mimeType", mimeType)
                put("title", title)
                put("chunkBase64", Base64.encodeToString(slice, Base64.NO_WRAP))
                put("isVideo", false)
                put("allowRawVideoStream", false)
                put("timestampMs", System.currentTimeMillis())
            }.toString()
            if (!socket.send(frame)) {
                allSent = false
                break
            }
        }
        val now = System.currentTimeMillis()
        _relayState.value = _relayState.value.copy(
            lastCommandSummary = if (allSent) {
                "Uploaded original '$title' (${rawPhotoBytes.size / 1024} KB)"
            } else {
                "Original upload interrupted for '$title'"
            },
            lastTransferredBytes = _relayState.value.lastTransferredBytes + rawPhotoBytes.size,
            lastUpdatedMs = now
        )
        return Result.success(allSent)
    }

    fun requestOriginalPhoto(
        targetDeviceId: String,
        remoteSyncId: String
    ): Boolean {
        val check = RelayTransferPolicy.validateCommandAndPayload(
            commandType = RelayCommandType.REQUEST_ORIGINAL_PHOTO,
            isVideo = false,
            thumbnailBytesSize = 0,
            requestsRawStream = false
        )
        if (check.isFailure) return false
        val frame = JSONObject().apply {
            put("type", RelayCommandType.REQUEST_ORIGINAL_PHOTO.name)
            put("roomKey", securityPreferences.state.value.relayRoomKey)
            put("targetDeviceId", targetDeviceId)
            put("remoteSyncId", remoteSyncId)
            put("isVideo", false)
            put("allowRawVideoStream", false)
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        return activeWebSocket?.send(frame) == true
    }

    fun requestRawVideoStream(deviceId: String, remoteSyncId: String): Result<Unit> {
        return RelayTransferPolicy.validateCommandAndPayload(
            commandType = RelayCommandType.RAW_VIDEO_STREAM,
            isVideo = true,
            thumbnailBytesSize = 0,
            requestsRawStream = true
        )
    }

    private fun handleIncomingRelayMessage(text: String) {
        runCatching {
            val json = JSONObject(text)
            val type = json.optString("type", "RELAY_EVENT")
            _relayState.value = _relayState.value.copy(
                lastCommandSummary = "WS live push: $type",
                lastUpdatedMs = System.currentTimeMillis()
            )
            _signals.tryEmit(RelaySyncSignal.IncomingRemoteUpdate(text))
        }
    }
}
