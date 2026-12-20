package com.example.core.data.remote

import android.util.Base64
import com.example.core.data.local.VaultDatabaseSwitcher
import com.example.core.security.SecurityPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    CONNECTED_WS("WebSocket Connected"),
    LOCAL_BRIDGE_READY("Relay Bridge Ready"),
    ERROR("Relay Error")
}

enum class RelayCommandType {
    FETCH_METADATA_AND_THUMBS,
    PUSH_ENCRYPTED_COPY_METADATA,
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

data class RelayState(
    val status: RelayConnectionStatus = RelayConnectionStatus.LOCAL_BRIDGE_READY,
    val endpointUrl: String = SecurityPreferences.DEFAULT_RELAY_WS_URL,
    val lastCommandSummary: String = "Idle · Metadata & thumbnails only",
    val lastMetadataCount: Int = 0,
    val lastTransferredBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val rawVideoStreamingBlocked: Boolean = true
)

/**
 * Enforces the Master Mode relay transfer rule:
 * Only thumbnail previews (<= 64 KB) and file metadata are permitted across the relay;
 * raw video streaming is strictly rejected to preserve instant responsiveness and minimal
 * target CPU/bandwidth usage.
 */
object RelayTransferPolicy {
    const val ALLOW_RAW_VIDEO_STREAMING = false
    const val MAX_THUMBNAIL_BYTES = 65_536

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
        if (thumbnailBytesSize < 0 || thumbnailBytesSize > MAX_THUMBNAIL_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "Relay thumbnail payload (${thumbnailBytesSize} B) exceeds $MAX_THUMBNAIL_BYTES B cap" +
                        if (isVideo) " (video streams must remain thumbnail-only)." else "."
                )
            )
        }
        return Result.success(Unit)
    }
}

/**
 * WebSocket-based remote relay client supporting cross-network Master-to-Target command
 * dispatch and metadata + thumbnail-only transfers via OkHttp WebSockets, with seamless
 * loopback bridge support when offline or configured to the internal relay address.
 */
class VaultRelayClient(
    private val databaseSwitcher: VaultDatabaseSwitcher,
    private val securityPreferences: SecurityPreferences,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    private var activeWebSocket: WebSocket? = null

    private val _relayState = MutableStateFlow(
        RelayState(
            status = RelayConnectionStatus.LOCAL_BRIDGE_READY,
            endpointUrl = securityPreferences.state.value.relayServerUrl
        )
    )
    val relayState: StateFlow<RelayState> = _relayState.asStateFlow()

    fun connect(endpointUrl: String = securityPreferences.state.value.relayServerUrl) {
        val cleaned = endpointUrl.trim().ifBlank { SecurityPreferences.DEFAULT_RELAY_WS_URL }
        securityPreferences.setRelayServerUrl(cleaned)
        disconnect(resetState = false)

        if (!cleaned.startsWith("ws://") && !cleaned.startsWith("wss://")) {
            _relayState.value = _relayState.value.copy(
                status = RelayConnectionStatus.ERROR,
                endpointUrl = cleaned,
                lastCommandSummary = "Invalid relay URL (must start with wss:// or ws://)",
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        if (cleaned == SecurityPreferences.DEFAULT_RELAY_WS_URL) {
            _relayState.value = _relayState.value.copy(
                status = RelayConnectionStatus.LOCAL_BRIDGE_READY,
                endpointUrl = cleaned,
                lastCommandSummary = "Relay loopback bridge active · Metadata & thumbs only",
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        _relayState.value = _relayState.value.copy(
            status = RelayConnectionStatus.CONNECTING,
            endpointUrl = cleaned,
            lastCommandSummary = "Connecting to $cleaned...",
            lastUpdatedMs = System.currentTimeMillis()
        )

        val deviceId = securityPreferences.state.value.deviceId.ifBlank { "master_client" }
        val request = Request.Builder()
            .url(cleaned)
            .header("X-CalcVault-Device-Id", deviceId)
            .header("X-CalcVault-Metadata-Only", "true")
            .build()

        activeWebSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    _relayState.value = _relayState.value.copy(
                        status = RelayConnectionStatus.CONNECTED_WS,
                        endpointUrl = cleaned,
                        lastCommandSummary = "WebSocket connected · Metadata-only channel open",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleIncomingRelayMessage(text)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    activeWebSocket = null
                    _relayState.value = _relayState.value.copy(
                        status = RelayConnectionStatus.LOCAL_BRIDGE_READY,
                        endpointUrl = cleaned,
                        lastCommandSummary = "Remote WS unreachable (${t.message?.take(36) ?: "offline"}) · Using local bridge",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    activeWebSocket = null
                    _relayState.value = _relayState.value.copy(
                        status = RelayConnectionStatus.DISCONNECTED,
                        endpointUrl = cleaned,
                        lastCommandSummary = "WebSocket closed ($code)",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
        )
    }

    fun disconnect(resetState: Boolean = true) {
        activeWebSocket?.close(1000, "Master session closed")
        activeWebSocket = null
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
            lastCommandSummary = "Fetched ${metadataItems.size} metadata+thumb preview(s) (${transferredBytes / 1024} KB · raw video blocked)",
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
    ): Result<String> {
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
            put("deviceId", deviceId)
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

        activeWebSocket?.send(payloadJson)
        val now = System.currentTimeMillis()
        securityPreferences.recordRelaySync(now)
        _relayState.value = _relayState.value.copy(
            lastCommandSummary = "${commandType.name}: '$title' (${thumbSize / 1024} KB preview)",
            lastTransferredBytes = _relayState.value.lastTransferredBytes + payloadJson.length,
            lastUpdatedMs = now
        )
        return Result.success(payloadJson)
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
                lastCommandSummary = "WS recv: $type",
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }
}
