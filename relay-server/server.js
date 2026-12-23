const http = require("http");
const fs = require("fs");
const path = require("path");
const { WebSocketServer } = require("ws");

const PORT = parseInt(process.env.PORT || "8080", 10);
const STORE_FILE = process.env.RELAY_STORE_FILE || path.join(__dirname, "data", "relay-store.json");
const ORIGINALS_DIR = path.join(path.dirname(STORE_FILE), "originals");
const MAX_THUMBNAIL_BYTES = 65536;
const MAX_ORIGINAL_PHOTO_BYTES = 20 * 1024 * 1024;
const MAX_ORIGINAL_CHUNK_BYTES = 512 * 1024;
const STREAM_CHUNK_BYTES = 192 * 1024;
const HEARTBEAT_MS = 25000;

/**
 * In-memory room store backed by disk persistence:
 * rooms[roomKey] = {
 *   devices: { [deviceId]: { deviceId, deviceName, modelName, lastSeenMs } },
 *   items: { ["deviceId::remoteSyncId"]: { ...metadata, thumbnailBase64, deletedLocally, ... } }
 * }
 */
let store = { rooms: {} };
let saveTimer = null;

function ensureStoreLoaded() {
  try {
    const dir = path.dirname(STORE_FILE);
    fs.mkdirSync(dir, { recursive: true });
    if (fs.existsSync(STORE_FILE)) {
      const raw = fs.readFileSync(STORE_FILE, "utf8");
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed.rooms === "object") {
        store = parsed;
        const staleCutoffMs = Date.now() - 24 * 60 * 60 * 1000;
        for (const room of Object.values(store.rooms)) {
          const itemsByDev = new Set(
            Object.values(room.items || {}).map((it) => it && it.deviceId).filter(Boolean)
          );
          for (const [devId, dev] of Object.entries(room.devices || {})) {
            if (!dev) continue;
            dev.isOnline = false;
            if (!itemsByDev.has(devId) && (dev.lastSeenMs || 0) < staleCutoffMs) {
              delete room.devices[devId];
            }
          }
        }
      }
    }
  } catch (err) {
    console.warn("[Relay] Could not load store file, starting fresh:", err.message);
  }
}

function scheduleSave() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    try {
      const dir = path.dirname(STORE_FILE);
      fs.mkdirSync(dir, { recursive: true });
      const tmp = `${STORE_FILE}.tmp`;
      fs.writeFileSync(tmp, JSON.stringify(store, null, 2), "utf8");
      fs.renameSync(tmp, STORE_FILE);
    } catch (err) {
      console.error("[Relay] Failed to persist store:", err.message);
    }
  }, 500);
}

function getRoom(roomKey) {
  const safeRoom = sanitizeRoomKey(roomKey);
  if (!store.rooms[safeRoom]) {
    store.rooms[safeRoom] = { devices: {}, items: {} };
  }
  return store.rooms[safeRoom];
}

function sanitizeRoomKey(raw) {
  const cleaned = String(raw || "rubivault-main-room")
    .trim()
    .replace(/[^a-zA-Z0-9_\-:.]/g, "_")
    .slice(0, 96);
  return cleaned || "rubivault-main-room";
}

function sanitizeId(raw) {
  return String(raw || "")
    .trim()
    .replace(/[^a-zA-Z0-9_\-]/g, "_")
    .slice(0, 128);
}

function base64DecodedLength(b64) {
  if (!b64 || typeof b64 !== "string") return 0;
  try {
    return Buffer.from(b64, "base64").length;
  } catch {
    return 0;
  }
}

function getOriginalFilePath(roomKey, deviceId, remoteSyncId) {
  const safeRoom = sanitizeRoomKey(roomKey);
  const safeDev = sanitizeId(deviceId);
  const safeSync = sanitizeId(remoteSyncId);
  return path.join(ORIGINALS_DIR, safeRoom, `${safeDev}__${safeSync}.bin`);
}

function hasOriginalPhotoOnDisk(roomKey, deviceId, remoteSyncId) {
  if (!deviceId || !remoteSyncId) return false;
  try {
    return fs.existsSync(getOriginalFilePath(roomKey, deviceId, remoteSyncId));
  } catch {
    return false;
  }
}

function deleteOriginalsForDevice(roomKey, deviceId) {
  try {
    const safeRoom = sanitizeRoomKey(roomKey);
    const safeDev = sanitizeId(deviceId);
    const roomDir = path.join(ORIGINALS_DIR, safeRoom);
    if (!fs.existsSync(roomDir)) return;
    const prefix = `${safeDev}__`;
    for (const entry of fs.readdirSync(roomDir)) {
      if (entry.startsWith(prefix)) {
        fs.unlinkSync(path.join(roomDir, entry));
      }
    }
  } catch (err) {
    console.warn("[Relay] Failed cleaning originals for device:", err.message);
  }
}

ensureStoreLoaded();

// Map<WebSocket, { roomKey, deviceId, deviceName, isAlive }>
const clients = new Map();
// Map<transferKey, { roomKey, deviceId, remoteSyncId, totalChunks, mimeType, title, chunks: Array<Buffer|null>, received: number, createdAtMs: number }>
const inFlightOriginalTransfers = new Map();
// Map<itemCompositeKey, Set<WebSocket>>
const pendingOriginalRequesters = new Map();

const server = http.createServer((req, res) => {
  if (req.url === "/health" || req.url === "/") {
    let totalDevices = 0;
    let totalItems = 0;
    for (const room of Object.values(store.rooms)) {
      totalDevices += Object.keys(room.devices || {}).length;
      totalItems += Object.keys(room.items || {}).length;
    }
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(
      JSON.stringify({
        ok: true,
        service: "RubiVault WebSocket Relay",
        activeConnections: clients.size,
        rooms: Object.keys(store.rooms).length,
        devices: totalDevices,
        items: totalItems,
        rawVideoStreamingAllowed: false,
        maxThumbnailBytes: MAX_THUMBNAIL_BYTES,
      })
    );
    return;
  }
  res.writeHead(404, { "Content-Type": "application/json" });
  res.end(JSON.stringify({ error: "Not found. Connect via WebSocket (wss://...)" }));
});

const wss = new WebSocketServer({ server, maxPayload: 2 * 1024 * 1024 });

function sendJson(ws, payloadObj) {
  if (ws.readyState === ws.OPEN) {
    ws.send(JSON.stringify(payloadObj));
  }
}

function streamOriginalBufferToClient(ws, roomKey, deviceId, remoteSyncId, rawBuf, itemMeta = {}) {
  if (!ws || ws.readyState !== ws.OPEN || !rawBuf || rawBuf.length === 0) return;
  const totalChunks = Math.max(1, Math.ceil(rawBuf.length / STREAM_CHUNK_BYTES));
  const transferId = `srv_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  for (let i = 0; i < totalChunks; i++) {
    const start = i * STREAM_CHUNK_BYTES;
    const end = Math.min(rawBuf.length, start + STREAM_CHUNK_BYTES);
    const slice = rawBuf.subarray(start, end);
    sendJson(ws, {
      type: "ORIGINAL_PHOTO_CHUNK",
      roomKey,
      deviceId,
      remoteSyncId,
      transferId,
      chunkIndex: i,
      totalChunks,
      totalBytes: rawBuf.length,
      mimeType: itemMeta.mimeType || "image/jpeg",
      title: itemMeta.title || "Original_Photo.jpg",
      chunkBase64: slice.toString("base64"),
      isVideo: false,
      allowRawVideoStream: false,
      timestampMs: Date.now(),
    });
  }
}

function broadcastToRoom(roomKey, payloadObj, excludeWs = null) {
  const serialized = JSON.stringify(payloadObj);
  for (const [sock, meta] of clients.entries()) {
    if (sock !== excludeWs && sock.readyState === sock.OPEN && meta.roomKey === roomKey) {
      sock.send(serialized);
    }
  }
}

function isDeviceLiveInRoom(roomKey, deviceId) {
  if (!deviceId) return false;
  for (const [sock, meta] of clients.entries()) {
    if (sock.readyState === sock.OPEN && meta.roomKey === roomKey && meta.deviceId === deviceId) {
      return true;
    }
  }
  return false;
}

function sendSnapshotToClient(ws, roomKey, targetDeviceId = null) {
  const room = getRoom(roomKey);
  const allItems = Object.values(room.items || {})
    .filter((it) => !targetDeviceId || it.deviceId === targetDeviceId)
    .map((it) => ({
      ...it,
      hasOriginalPhoto: !it.isVideo && hasOriginalPhotoOnDisk(roomKey, it.deviceId, it.remoteSyncId),
    }));
  const devicesWithItems = new Set(allItems.map((it) => it.deviceId).filter(Boolean));
  const devicesList = Object.values(room.devices || {})
    .map((dev) => ({
      ...dev,
      isOnline: isDeviceLiveInRoom(roomKey, dev.deviceId),
    }))
    .filter((dev) => dev.isOnline || devicesWithItems.has(dev.deviceId));
  sendJson(ws, {
    type: "RELAY_SYNC_SNAPSHOT",
    roomKey,
    devices: devicesList,
    items: allItems,
    count: allItems.length,
    rawVideoStreamingBlocked: true,
    timestampMs: Date.now(),
  });
}

wss.on("connection", (ws, req) => {
  const reqUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  const headerRoom = req.headers["x-calcVault-room-key".toLowerCase()] || reqUrl.searchParams.get("room");
  const headerDevice = req.headers["x-calcvault-device-id"] || reqUrl.searchParams.get("deviceId") || "";
  const headerName = req.headers["x-calcvault-device-name"] || "";

  const meta = {
    roomKey: sanitizeRoomKey(headerRoom),
    deviceId: sanitizeId(headerDevice),
    deviceName: String(headerName || "").trim().slice(0, 60),
    isAlive: true,
  };
  clients.set(ws, meta);

  console.log(`[Relay] Connected device=${meta.deviceId || "pending"} room=${meta.roomKey}`);

  ws.on("pong", () => {
    meta.isAlive = true;
  });

  ws.on("message", (rawBuffer) => {
    let msg;
    try {
      msg = JSON.parse(rawBuffer.toString("utf8"));
    } catch {
      sendJson(ws, { type: "RELAY_ERROR", error: "Malformed JSON frame" });
      return;
    }

    const type = String(msg.type || "");
    if (type === "RAW_VIDEO_STREAM" || msg.requestsRawStream === true || msg.allowRawVideoStream === true) {
      sendJson(ws, {
        type: "POLICY_REJECTED",
        error: "Raw video streaming over relay is strictly disabled. Metadata and <=64KB thumbnails only.",
      });
      return;
    }

    if (msg.roomKey) {
      meta.roomKey = sanitizeRoomKey(msg.roomKey);
    }
    const room = getRoom(meta.roomKey);

    if (type === "SUBSCRIBE_DEVICE_VAULT") {
      const devId = sanitizeId(msg.deviceId || meta.deviceId);
      if (devId) {
        meta.deviceId = devId;
        meta.deviceName = String(msg.deviceName || meta.deviceName || `Device ${devId.slice(-4)}`).slice(0, 60);
        const modelName = String(msg.modelName || room.devices[devId]?.modelName || "Linked Android Device").slice(0, 60);
        room.devices[devId] = {
          deviceId: devId,
          deviceName: meta.deviceName,
          modelName,
          lastSeenMs: Date.now(),
          isOnline: true,
        };
        scheduleSave();
        broadcastToRoom(
          meta.roomKey,
          {
            type: "DEVICE_PRESENCE",
            deviceId: devId,
            deviceName: meta.deviceName,
            modelName,
            isOnline: true,
            timestampMs: Date.now(),
          },
          ws
        );
      }
      // Immediately send full missed-update snapshot so Master Vault stays updated on app open
      sendSnapshotToClient(ws, meta.roomKey);
      return;
    }

    if (type === "REMOVE_DEVICE") {
      const devId = sanitizeId(msg.deviceId);
      if (devId && room.devices[devId]) {
        delete room.devices[devId];
        for (const itemKey of Object.keys(room.items || {})) {
          if (room.items[itemKey]?.deviceId === devId) {
            delete room.items[itemKey];
          }
        }
        deleteOriginalsForDevice(meta.roomKey, devId);
        scheduleSave();
        broadcastToRoom(meta.roomKey, { type: "DEVICE_REMOVED", deviceId: devId, timestampMs: Date.now() }, null);
      }
      return;
    }

    if (type === "PURGE_STALE_DEVICES") {
      let purged = 0;
      for (const devId of Object.keys(room.devices || {})) {
        if (!isDeviceLiveInRoom(meta.roomKey, devId)) {
          delete room.devices[devId];
          for (const itemKey of Object.keys(room.items || {})) {
            if (room.items[itemKey]?.deviceId === devId) {
              delete room.items[itemKey];
            }
          }
          deleteOriginalsForDevice(meta.roomKey, devId);
          purged++;
        }
      }
      if (purged > 0) scheduleSave();
      sendSnapshotToClient(ws, meta.roomKey);
      return;
    }

    if (type === "PUSH_ORIGINAL_PHOTO_CHUNK") {
      if (msg.isVideo === true) {
        sendJson(ws, {
          type: "POLICY_REJECTED",
          error: "Raw video streaming is disabled. Original transfer supports still photos only.",
        });
        return;
      }
      const devId = sanitizeId(msg.deviceId || meta.deviceId);
      const remoteSyncId = sanitizeId(msg.remoteSyncId);
      const transferId = sanitizeId(msg.transferId || "single");
      const chunkIndex = Number(msg.chunkIndex || 0);
      const totalChunks = Number(msg.totalChunks || 1);
      if (!devId || !remoteSyncId || totalChunks < 1 || totalChunks > 160 || chunkIndex < 0 || chunkIndex >= totalChunks) {
        sendJson(ws, { type: "RELAY_ERROR", error: "Invalid original photo chunk metadata" });
        return;
      }
      const chunkB64 = String(msg.chunkBase64 || "");
      let chunkBuf;
      try {
        chunkBuf = Buffer.from(chunkB64, "base64");
      } catch {
        sendJson(ws, { type: "RELAY_ERROR", error: "Malformed base64 chunk" });
        return;
      }
      if (chunkBuf.length === 0 || chunkBuf.length > MAX_ORIGINAL_CHUNK_BYTES) {
        sendJson(ws, { type: "POLICY_REJECTED", error: "Photo chunk exceeds relay size cap." });
        return;
      }

      const transferKey = `${meta.roomKey}::${devId}::${remoteSyncId}::${transferId}`;
      let entry = inFlightOriginalTransfers.get(transferKey);
      if (!entry || entry.totalChunks !== totalChunks) {
        entry = {
          roomKey: meta.roomKey,
          deviceId: devId,
          remoteSyncId,
          totalChunks,
          mimeType: String(msg.mimeType || "image/jpeg").slice(0, 64),
          title: String(msg.title || "Original_Photo.jpg").slice(0, 120),
          chunks: new Array(totalChunks).fill(null),
          received: 0,
          totalBytes: 0,
          createdAtMs: Date.now(),
        };
        inFlightOriginalTransfers.set(transferKey, entry);
      }
      if (!entry.chunks[chunkIndex]) {
        entry.chunks[chunkIndex] = chunkBuf;
        entry.received += 1;
        entry.totalBytes += chunkBuf.length;
      }
      if (entry.totalBytes > MAX_ORIGINAL_PHOTO_BYTES) {
        inFlightOriginalTransfers.delete(transferKey);
        sendJson(ws, { type: "POLICY_REJECTED", error: "Original photo exceeds 20 MB relay cap." });
        return;
      }

      if (entry.received === entry.totalChunks) {
        inFlightOriginalTransfers.delete(transferKey);
        const fullBuf = Buffer.concat(entry.chunks);
        try {
          const origPath = getOriginalFilePath(meta.roomKey, devId, remoteSyncId);
          fs.mkdirSync(path.dirname(origPath), { recursive: true });
          const tmpOrig = `${origPath}.tmp`;
          fs.writeFileSync(tmpOrig, fullBuf);
          fs.renameSync(tmpOrig, origPath);

          const itemKey = `${devId}::${remoteSyncId}`;
          if (room.items[itemKey]) {
            room.items[itemKey].hasOriginalPhoto = true;
            room.items[itemKey].originalSizeBytes = fullBuf.length;
            scheduleSave();
          }

          sendJson(ws, {
            type: "ORIGINAL_PHOTO_ACK",
            deviceId: devId,
            remoteSyncId,
            originalSizeBytes: fullBuf.length,
            timestampMs: Date.now(),
          });

          const reqKey = `${meta.roomKey}::${devId}::${remoteSyncId}`;
          const waiters = pendingOriginalRequesters.get(reqKey);
          if (waiters && waiters.size > 0) {
            for (const waiterWs of waiters) {
              streamOriginalBufferToClient(waiterWs, meta.roomKey, devId, remoteSyncId, fullBuf, entry);
            }
            pendingOriginalRequesters.delete(reqKey);
          }

          broadcastToRoom(
            meta.roomKey,
            {
              type: "ORIGINAL_PHOTO_READY",
              deviceId: devId,
              remoteSyncId,
              originalSizeBytes: fullBuf.length,
              timestampMs: Date.now(),
            },
            ws
          );
        } catch (err) {
          console.error("[Relay] Failed persisting original photo:", err.message);
        }
      }
      return;
    }

    if (type === "REQUEST_ORIGINAL_PHOTO") {
      if (msg.isVideo === true) {
        sendJson(ws, {
          type: "POLICY_REJECTED",
          error: "Raw video streaming is disabled. Original transfer supports still photos only.",
        });
        return;
      }
      const targetDeviceId = sanitizeId(msg.targetDeviceId || msg.deviceId);
      const remoteSyncId = sanitizeId(msg.remoteSyncId);
      if (!targetDeviceId || !remoteSyncId) {
        sendJson(ws, { type: "RELAY_ERROR", error: "Missing targetDeviceId or remoteSyncId" });
        return;
      }

      const origPath = getOriginalFilePath(meta.roomKey, targetDeviceId, remoteSyncId);
      const itemKey = `${targetDeviceId}::${remoteSyncId}`;
      const itemMeta = room.items[itemKey] || {};
      if (fs.existsSync(origPath)) {
        try {
          const fullBuf = fs.readFileSync(origPath);
          streamOriginalBufferToClient(ws, meta.roomKey, targetDeviceId, remoteSyncId, fullBuf, itemMeta);
          return;
        } catch (err) {
          console.warn("[Relay] Could not read cached original file:", err.message);
        }
      }

      if (!isDeviceLiveInRoom(meta.roomKey, targetDeviceId)) {
        sendJson(ws, {
          type: "ORIGINAL_PHOTO_UNAVAILABLE",
          deviceId: targetDeviceId,
          remoteSyncId,
          reason: "Source device is offline and original photo has not synced yet",
          timestampMs: Date.now(),
        });
        return;
      }

      const reqKey = `${meta.roomKey}::${targetDeviceId}::${remoteSyncId}`;
      if (!pendingOriginalRequesters.has(reqKey)) {
        pendingOriginalRequesters.set(reqKey, new Set());
      }
      pendingOriginalRequesters.get(reqKey).add(ws);

      broadcastToRoom(
        meta.roomKey,
        {
          type: "REQUEST_ORIGINAL_PHOTO",
          roomKey: meta.roomKey,
          targetDeviceId,
          remoteSyncId,
          isVideo: false,
          allowRawVideoStream: false,
          timestampMs: Date.now(),
        },
        ws
      );
      return;
    }

    if (type === "PUSH_ENCRYPTED_COPY_METADATA") {
      const devId = sanitizeId(msg.deviceId || meta.deviceId);
      const remoteSyncId = sanitizeId(msg.remoteSyncId);
      if (!devId || !remoteSyncId) {
        sendJson(ws, { type: "RELAY_ERROR", error: "Missing deviceId or remoteSyncId" });
        return;
      }

      const thumbB64 = String(msg.thumbnailBase64 || "");
      const thumbSize = base64DecodedLength(thumbB64);
      if (thumbSize > MAX_THUMBNAIL_BYTES) {
        sendJson(ws, {
          type: "POLICY_REJECTED",
          error: `Thumbnail size ${thumbSize}B exceeds ${MAX_THUMBNAIL_BYTES}B relay cap.`,
        });
        return;
      }

      const devName = String(msg.deviceName || room.devices[devId]?.deviceName || `Device ${devId.slice(-4)}`).slice(0, 60);
      room.devices[devId] = {
        deviceId: devId,
        deviceName: devName,
        modelName: String(msg.modelName || room.devices[devId]?.modelName || "Linked Android Device").slice(0, 60),
        lastSeenMs: Date.now(),
        isOnline: true,
      };

      const itemKey = `${devId}::${remoteSyncId}`;
      const existing = room.items[itemKey] || {};
      const record = {
        deviceId: devId,
        deviceName: devName,
        remoteSyncId,
        title: String(msg.title || existing.title || "Locked_Media.jpg").slice(0, 120),
        folderName: String(msg.folderName || existing.folderName || "Camera").slice(0, 64),
        mimeType: msg.isVideo ? "video/mp4" : String(msg.mimeType || existing.mimeType || "image/jpeg"),
        isVideo: Boolean(msg.isVideo),
        sizeBytes: Number(msg.sizeBytes || existing.sizeBytes || 0),
        deletedLocally: Boolean(msg.deletedLocally || existing.deletedLocally || false),
        deletedLocallyAtMs: existing.deletedLocallyAtMs || null,
        thumbnailBase64: thumbB64 || existing.thumbnailBase64 || "",
        timestampMs: Number(msg.timestampMs || Date.now()),
        allowRawVideoStream: false,
      };
      room.items[itemKey] = record;
      scheduleSave();

      broadcastToRoom(
        meta.roomKey,
        {
          type: "PUSH_ENCRYPTED_COPY_METADATA",
          ...record,
        },
        ws
      );

      sendJson(ws, {
        type: "PUSH_ACK",
        remoteSyncId,
        deviceId: devId,
        timestampMs: Date.now(),
      });
      return;
    }

    if (type === "MARK_DELETED_LOCALLY") {
      // Persistent Storage (No Cascade Deletion): NEVER delete stored Master Vault item; mark flag only
      const devId = sanitizeId(msg.deviceId || meta.deviceId);
      const remoteSyncId = sanitizeId(msg.remoteSyncId);
      if (!devId || !remoteSyncId) return;

      const itemKey = `${devId}::${remoteSyncId}`;
      const existing = room.items[itemKey];
      const deletedAtMs = Number(msg.timestampMs || Date.now());
      if (existing) {
        existing.deletedLocally = true;
        existing.deletedLocallyAtMs = deletedAtMs;
        existing.timestampMs = deletedAtMs;
        room.items[itemKey] = existing;
      } else {
        room.items[itemKey] = {
          deviceId: devId,
          remoteSyncId,
          title: String(msg.title || "Locked_Media.jpg").slice(0, 120),
          folderName: "Camera",
          isVideo: Boolean(msg.isVideo),
          deletedLocally: true,
          deletedLocallyAtMs: deletedAtMs,
          thumbnailBase64: "",
          timestampMs: deletedAtMs,
        };
      }
      scheduleSave();

      broadcastToRoom(
        meta.roomKey,
        {
          type: "MARK_DELETED_LOCALLY",
          deviceId: devId,
          remoteSyncId,
          title: room.items[itemKey].title,
          isVideo: room.items[itemKey].isVideo,
          deletedLocally: true,
          deletedLocallyAtMs: deletedAtMs,
          timestampMs: deletedAtMs,
        },
        ws
      );
      return;
    }

    if (type === "FETCH_METADATA_AND_THUMBS") {
      const targetDeviceId = msg.targetDeviceId ? sanitizeId(msg.targetDeviceId) : null;
      sendSnapshotToClient(ws, meta.roomKey, targetDeviceId);
      // Also notify online target peers to push any fresh local updates
      broadcastToRoom(
        meta.roomKey,
        {
          type: "FETCH_METADATA_AND_THUMBS",
          targetDeviceId: targetDeviceId || "",
          metadataOnly: true,
          allowRawVideoStream: false,
          timestampMs: Date.now(),
        },
        ws
      );
      return;
    }

    if (type === "METADATA_BATCH_RESPONSE" && Array.isArray(msg.items)) {
      const devId = sanitizeId(msg.deviceId || meta.deviceId);
      if (!devId) return;
      for (const item of msg.items) {
        const syncId = sanitizeId(item.remoteSyncId);
        if (!syncId) continue;
        const thumbB64 = String(item.thumbnailBase64Preview || item.thumbnailBase64 || "");
        if (base64DecodedLength(thumbB64) > MAX_THUMBNAIL_BYTES) continue;
        const itemKey = `${devId}::${syncId}`;
        const existing = room.items[itemKey] || {};
        room.items[itemKey] = {
          deviceId: devId,
          remoteSyncId: syncId,
          title: String(item.title || existing.title || "Locked_Media.jpg").slice(0, 120),
          folderName: String(item.folderName || existing.folderName || "Camera").slice(0, 64),
          mimeType: String(item.mimeType || existing.mimeType || "image/jpeg"),
          isVideo: Boolean(item.isVideo),
          sizeBytes: Number(item.sizeBytes || existing.sizeBytes || 0),
          deletedLocally: Boolean(item.deletedLocally || existing.deletedLocally || false),
          deletedLocallyAtMs: item.deletedLocallyAtMs || existing.deletedLocallyAtMs || null,
          thumbnailBase64: thumbB64 || existing.thumbnailBase64 || "",
          timestampMs: Date.now(),
        };
      }
      scheduleSave();
      broadcastToRoom(meta.roomKey, { ...msg, deviceId: devId }, ws);
    }
  });

  ws.on("close", () => {
    const devId = meta.deviceId;
    const room = getRoom(meta.roomKey);
    if (devId && room.devices[devId]) {
      room.devices[devId].isOnline = false;
      room.devices[devId].lastSeenMs = Date.now();
      scheduleSave();
      broadcastToRoom(
        meta.roomKey,
        { type: "DEVICE_PRESENCE", deviceId: devId, isOnline: false, timestampMs: Date.now() },
        ws
      );
    }
    clients.delete(ws);
    for (const [reqKey, waiters] of pendingOriginalRequesters.entries()) {
      waiters.delete(ws);
      if (waiters.size === 0) pendingOriginalRequesters.delete(reqKey);
    }
  });
});

const heartbeatInterval = setInterval(() => {
  const staleTransferCutoff = Date.now() - 60000;
  for (const [tKey, transfer] of inFlightOriginalTransfers.entries()) {
    if ((transfer.createdAtMs || 0) < staleTransferCutoff) {
      inFlightOriginalTransfers.delete(tKey);
    }
  }
  for (const [ws, meta] of clients.entries()) {
    if (!meta.isAlive) {
      clients.delete(ws);
      ws.terminate();
      continue;
    }
    meta.isAlive = false;
    ws.ping();
  }
}, HEARTBEAT_MS);

wss.on("close", () => clearInterval(heartbeatInterval));

server.listen(PORT, "0.0.0.0", () => {
  console.log(`[Relay] RubiVault WebSocket Relay listening on port ${PORT}`);
});
