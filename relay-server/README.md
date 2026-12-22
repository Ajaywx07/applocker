# RubiVault WebSocket Relay Server

Lightweight, metadata-only & encrypted-thumbnail (`<= 64 KB`) WebSocket relay server for **CalcVault / RubiVault** Master Console real-time multi-device sync across separate networks.

## Features
- **Zero-Firebase Fallback / Real-Time Bridge**: Works independently or alongside Firebase Firestore.
- **Private Room Secret (`roomKey`) Isolation**: Phones sharing the same `wss://...` URL and Room Key sync exclusively with each other.
- **Instant Catch-Up Replay (`RELAY_SYNC_SNAPSHOT`)**: Stores latest device metadata + thumbnail previews on disk (`data/relay-store.json`) and immediately sends missed updates when Master opens the app.
- **No-Cascade Retention**: `MARK_DELETED_LOCALLY` marks items `deletedLocally: true` without deleting Master Vault copies.
- **Strict Bandwidth Guard**: Rejects `RAW_VIDEO_STREAM` and thumbnails exceeding `65,536` bytes.

---

## Deploy Kaise Karein (2 Minute Guide)

### Option A: Render.com (Sabse Aasan — Free Tier)
1. Apna repo GitHub par push karein (`relay-server/` folder ke saath).
2. [Render.com](https://render.com) → **New +** → **Web Service** → apna GitHub repo select karein.
3. Settings:
   - **Root Directory**: `relay-server`
   - **Runtime**: `Node`
   - **Build Command**: `npm install`
   - **Start Command**: `npm start`
4. Deploy hone ke baad aapko URL milega jaise `https://rubivault-relay.onrender.com`.
5. App ke **Master Console → Relay URL** mein daalein:
   `wss://rubivault-relay.onrender.com`
   Aur **Room Secret Key** dono phones mein same rakhein (e.g. `my-private-vault-2026`).

### Option B: Google Cloud Run
```bash
cd relay-server
gcloud run deploy rubivault-relay --source . --allow-unauthenticated --port 8080 --session-affinity
```
Cloud Run se mila URL `https://...` ko `wss://...` banakar app mein daalein.

### Option C: Local Computer / Termux par Test
```bash
cd relay-server
npm install
npm start
# Health check: http://localhost:8080/health
# Same Wi-Fi par phone ke Relay URL mein daalein: ws://<YOUR_PC_IP>:8080
```
