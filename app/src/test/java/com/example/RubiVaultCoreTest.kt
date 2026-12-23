package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.calculator.EvalResult
import com.example.core.calculator.ExpressionEvaluator
import com.example.core.calculator.PinRouter
import com.example.core.calculator.RouteDecision
import com.example.core.calculator.UnitCategory
import com.example.core.calculator.UnitConverter
import com.example.core.security.PinHasher
import com.example.core.security.SecurityPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RubiVaultCoreTest {

    @Test
    fun `expression evaluator handles basic and scientific expressions`() {
        val add = ExpressionEvaluator.evaluate("12+34×2") as EvalResult.Success
        assertEquals("80", add.formatted)

        val sinDeg = ExpressionEvaluator.evaluate("sin(30)", useDegrees = true) as EvalResult.Success
        assertEquals(0.5, sinDeg.value, 1e-6)

        val fact = ExpressionEvaluator.evaluate("5!") as EvalResult.Success
        assertEquals("120", fact.formatted)

        val root = ExpressionEvaluator.evaluate("√(81)+2^3") as EvalResult.Success
        assertEquals("17", root.formatted)

        val divZero = ExpressionEvaluator.evaluate("9÷0")
        assertTrue(divZero is EvalResult.Error)
    }

    @Test
    fun `unit converter computes length and temperature accurately`() {
        val lenOpts = UnitConverter.unitsByCategory.getValue(UnitCategory.LENGTH)
        val km = lenOpts.first { it.id == "km" }
        val m = lenOpts.first { it.id == "m" }
        assertEquals(2500.0, UnitConverter.convert(UnitCategory.LENGTH, 2.5, km, m), 1e-6)

        val tempOpts = UnitConverter.unitsByCategory.getValue(UnitCategory.TEMPERATURE)
        val c = tempOpts.first { it.id == "c" }
        val f = tempOpts.first { it.id == "f" }
        assertEquals(212.0, UnitConverter.convert(UnitCategory.TEMPERATURE, 100.0, c, f), 1e-6)
    }

    @Test
    fun `pin hasher salts hashes uniquely and verifies accurately`() {
        val h1 = PinHasher.hashPin("4321")
        val h2 = PinHasher.hashPin("4321")
        assertNotEquals(h1, h2)
        assertTrue(PinHasher.verifyPin("4321", h1))
        assertFalse(PinHasher.verifyPin("4322", h1))
    }

    @Test
    fun `pin router enforces fixed master pin and isolates primary and decoy routes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SecurityPreferences(context)
        assertFalse(prefs.state.value.hasPrimaryPin)

        prefs.setPrimaryPin("2580")
        prefs.setDecoyPin("1122")
        assertTrue(prefs.state.value.hasPrimaryPin)
        assertTrue(prefs.state.value.hasDecoyPin)

        // Primary and Decoy PINs cannot collide with fixed Master PIN (349573) or each other
        assertTrue(prefs.isPinColliding("349573", exclude = "PRIMARY"))
        assertTrue(prefs.isPinColliding("1122", exclude = "PRIMARY"))
        assertFalse(prefs.isPinColliding("7788", exclude = "PRIMARY"))

        val router = PinRouter(prefs)
        assertEquals(RouteDecision.OpenPrimaryVault, router.evaluateTrigger("2580"))
        assertEquals(RouteDecision.OpenDecoyVault, router.evaluateTrigger("1122"))
        assertEquals(RouteDecision.OpenMasterConsole, router.evaluateTrigger("349573"))

        // Expressions containing operators or decimals must always calculate normally
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("349573+0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("2580+0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("2580.0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("9999"))
    }

    @Test
    fun `launcher alias catalog provides 5 neutral and 5 girlfriend icons and switches exclusively`() {
        val all = com.example.core.security.LauncherAliasOption.entries
        assertEquals(10, all.size)
        assertEquals(5, all.count { it.group == com.example.core.security.AliasGroup.NEUTRAL })
        assertEquals(5, all.count { it.group == com.example.core.security.AliasGroup.PERSONAL })
        assertEquals(10, all.map { it.classNameSuffix }.toSet().size)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        all.forEach { alias ->
            assertTrue(alias.previewResId != 0)
            assertTrue(alias.mipmapResId != 0)
            assertTrue(context.resources.getResourceName(alias.previewResId).isNotBlank())
            assertTrue(context.resources.getResourceName(alias.mipmapResId).isNotBlank())
            val comp = com.example.core.security.AliasManager.resolveComponentName(context, alias)
            assertEquals("com.example${alias.classNameSuffix}", comp.className)
        }

        val switchCouple = com.example.core.security.AliasManager.switchLauncherAlias(
            context,
            com.example.core.security.LauncherAliasOption.GF_COUPLE
        )
        assertTrue(switchCouple.success)
        assertEquals(1, switchCouple.activeLauncherCount)
        assertEquals(9, switchCouple.disabledCount)
        assertEquals(
            com.example.core.security.LauncherAliasOption.GF_COUPLE,
            com.example.core.security.AliasManager.detectActiveManifestAlias(context)
        )
        all.forEach { alias ->
            val comp = com.example.core.security.AliasManager.resolveComponentName(context, alias)
            val expectedState = if (alias == com.example.core.security.LauncherAliasOption.GF_COUPLE) {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            assertEquals(expectedState, pm.getComponentEnabledSetting(comp))
        }

        val prefs1 = SecurityPreferences(context)
        prefs1.setAlias(com.example.core.security.LauncherAliasOption.SCICALC)
        val switchSci = com.example.core.security.AliasManager.ensurePersistedAliasApplied(
            context,
            SecurityPreferences(context).state.value.activeAlias
        )
        assertTrue(switchSci.success)
        assertEquals(1, switchSci.activeLauncherCount)
        assertEquals(
            com.example.core.security.LauncherAliasOption.SCICALC,
            com.example.core.security.AliasManager.detectActiveManifestAlias(context)
        )
        assertTrue(
            com.example.core.security.AliasManager.isAliasExclusivelyActive(
                context,
                com.example.core.security.LauncherAliasOption.SCICALC
            )
        )
    }

    @Test
    fun `workmanager sync scheduler builds and enqueues auto sync and deletion jobs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = androidx.work.Configuration.Builder().build()
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context, config)

        val syncReq = com.example.core.sync.VaultSyncScheduler.buildMediaSyncRequest(42L, "sync_id_42")
        assertTrue(syncReq.tags.contains(com.example.core.sync.VaultSyncScheduler.TAG_AUTO_SYNC))
        assertEquals(
            com.example.core.sync.VaultAutoSyncWorker.ACTION_SYNC_LOCKED_MEDIA,
            syncReq.workSpec.input.getString(com.example.core.sync.VaultAutoSyncWorker.KEY_ACTION)
        )

        val delReq = com.example.core.sync.VaultSyncScheduler.buildDeletionTrackingRequest("sync_id_42", 123456L)
        assertTrue(delReq.tags.contains(com.example.core.sync.VaultSyncScheduler.TAG_DELETION_SYNC))
        assertEquals(
            com.example.core.sync.VaultAutoSyncWorker.ACTION_MARK_DELETED_LOCALLY,
            delReq.workSpec.input.getString(com.example.core.sync.VaultAutoSyncWorker.KEY_ACTION)
        )

        com.example.core.sync.VaultSyncScheduler.enqueueMediaSync(context, 42L, "sync_id_42")
        val workInfos = androidx.work.WorkManager.getInstance(context)
            .getWorkInfosByTag(com.example.core.sync.VaultSyncScheduler.TAG_AUTO_SYNC)
            .get()
        assertTrue(workInfos.isNotEmpty())
    }

    @Test
    fun `no cascade deletion marks companion item Deleted Locally instead of removing copy`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val deviceId = container.securityPreferences.state.value.deviceId
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            dao.upsertPairedDevice(
                com.example.core.data.local.PairedDeviceEntity(
                    deviceId = deviceId,
                    deviceName = "This Device",
                    modelName = "Test Phone"
                )
            )
            val syncId = "sync_test_no_cascade_01"
            dao.insertCompanionMedia(
                com.example.core.data.local.CompanionMediaEntity(
                    deviceId = deviceId,
                    title = "Secret_Sunset.jpg",
                    folderName = "Camera",
                    sizeBytes = 20480L,
                    isLockedInVault = true,
                    isHiddenFromGallery = true,
                    remoteSyncId = syncId,
                    deletedLocally = false,
                    syncState = "SYNCED"
                )
            )

            // Default Master Exclusion Flag is ON -> local delete marks Deleted Locally without erasing record
            container.securityPreferences.setRelayServerUrl(SecurityPreferences.LEGACY_BRIDGE_WS_URL)
            container.securityPreferences.setMasterExclusionRetainRemote(true)
            val retainResult = container.vaultRepository.applyLocalDeletionTracking(syncId, 999999L)
            assertTrue(retainResult.isSuccess)
            val retainedItem = dao.findCompanionBySyncId(deviceId, syncId)
            assertTrue(retainedItem != null)
            assertTrue(retainedItem!!.deletedLocally)
            assertEquals("DELETED_LOCALLY", retainedItem.syncState)
            assertEquals(999999L, retainedItem.deletedLocallyAtMs)

            // Opting out of Master Exclusion allows cascade deletion
            container.securityPreferences.setMasterExclusionRetainRemote(false)
            val cascadeResult = container.vaultRepository.applyLocalDeletionTracking(syncId, 1000000L)
            assertTrue(cascadeResult.isSuccess)
            val deletedItem = dao.findCompanionBySyncId(deviceId, syncId)
            assertEquals(null, deletedItem)
        }

    @Test
    fun `relay client enforces metadata only transfer and blocks raw video streaming`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val deviceId = container.securityPreferences.state.value.deviceId
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            dao.insertCompanionMedia(
                com.example.core.data.local.CompanionMediaEntity(
                    deviceId = deviceId,
                    title = "Vacation_Clip.mp4",
                    folderName = "Videos",
                    mimeType = "video/mp4",
                    isVideo = true,
                    sizeBytes = 15_000_000L,
                    isLockedInVault = true,
                    remoteSyncId = "sync_video_01",
                    deletedLocally = true,
                    deletedLocallyAtMs = 77777L,
                    syncState = "DELETED_LOCALLY"
                )
            )

            // Raw video streaming over relay must be rejected
            val streamAttempt = container.vaultRelayClient.requestRawVideoStream(deviceId, "sync_video_01")
            assertTrue(streamAttempt.isFailure)
            assertTrue(streamAttempt.exceptionOrNull() is SecurityException)

            // Oversized thumbnail exceeding 64KB cap must be rejected
            val oversizedRes = com.example.core.data.remote.RelayTransferPolicy.validateCommandAndPayload(
                commandType = com.example.core.data.remote.RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA,
                isVideo = true,
                thumbnailBytesSize = com.example.core.data.remote.RelayTransferPolicy.MAX_THUMBNAIL_BYTES + 1,
                requestsRawStream = false
            )
            assertTrue(oversizedRes.isFailure)

            // Metadata + thumbnail fetch must succeed and preserve Deleted Locally flag
            val metaRes = container.vaultRepository.fetchMetadataViaRelay(deviceId)
            assertTrue(metaRes.isSuccess)
            val metas = metaRes.getOrThrow()
            val clipMeta = metas.first { it.remoteSyncId == "sync_video_01" }
            assertTrue(clipMeta.isVideo)
            assertTrue(clipMeta.deletedLocally)
            assertTrue(clipMeta.rawStreamBlocked)
        }

    @Test
    fun `workmanager retry flush scheduler requires connected network constraint`() {
        val req = com.example.core.sync.VaultSyncScheduler.buildRetryFlushRequest()
        assertTrue(req.tags.contains(com.example.core.sync.VaultSyncScheduler.TAG_RETRY_FLUSH))
        assertEquals(
            com.example.core.sync.VaultAutoSyncWorker.ACTION_FLUSH_RETRY_QUEUE,
            req.workSpec.input.getString(com.example.core.sync.VaultAutoSyncWorker.KEY_ACTION)
        )
        assertEquals(
            androidx.work.NetworkType.CONNECTED,
            req.workSpec.constraints.requiredNetworkType
        )
    }

    @Test
    fun `offline retry queue tracks pending count on device telemetry and clears on flush`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val deviceId = container.securityPreferences.state.value.deviceId
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            dao.upsertPairedDevice(
                com.example.core.data.local.PairedDeviceEntity(
                    deviceId = deviceId,
                    deviceName = "This Device",
                    modelName = "Test Phone"
                )
            )
            dao.insertCompanionMedia(
                com.example.core.data.local.CompanionMediaEntity(
                    deviceId = deviceId,
                    title = "Queued_Offline_Shot.jpg",
                    folderName = "Camera",
                    sizeBytes = 4096L,
                    isLockedInVault = true,
                    isHiddenFromGallery = true,
                    remoteSyncId = "sync_retry_01",
                    deletedLocally = false,
                    syncState = "RETRY_QUEUED",
                    retryCount = 1,
                    lastSyncError = "Offline — queued for retry"
                )
            )

            // Flushing when online resolves pending retry item and clears pendingRetryCount
            container.securityPreferences.setRelayServerUrl(SecurityPreferences.LEGACY_BRIDGE_WS_URL)
            val flushRes = container.vaultRepository.flushOfflineRetryQueue()
            assertTrue(flushRes.isSuccess)
            assertTrue(flushRes.getOrThrow() >= 1)

            val flushedItem = dao.findCompanionBySyncId(deviceId, "sync_retry_01")
            assertEquals("SYNCED", flushedItem?.syncState)
            assertEquals(0, flushedItem?.retryCount)

            val updatedDevice = dao.getPairedDeviceById(deviceId)
            assertEquals(0, updatedDevice?.pendingRetryCount)
        }

    @Test
    fun `incoming websocket relay frame auto-registers linked peer device and syncs master item`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            val peerId = "dev_remote_peer_99"
            val pushJson = org.json.JSONObject()
                .put("type", com.example.core.data.remote.RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA.name)
                .put("deviceId", peerId)
                .put("remoteSyncId", "sync_peer_img_1")
                .put("title", "Peer_Portrait.jpg")
                .put("isVideo", false)
                .put("deletedLocally", false)
                .toString()

            container.vaultRepository.ingestRelayFrame(pushJson)

            val peerDevice = dao.getPairedDeviceById(peerId)
            assertTrue(peerDevice != null)
            assertEquals("ONLINE", peerDevice?.connectionStatus)

            val syncedItem = dao.findCompanionBySyncId(peerId, "sync_peer_img_1")
            assertTrue(syncedItem != null)
            assertEquals("Peer_Portrait.jpg", syncedItem?.title)
            assertEquals("SYNCED", syncedItem?.syncState)
            assertFalse(syncedItem!!.deletedLocally)

            // Subsequent local-deletion relay frame marks Deleted Locally without erasing Master copy
            val delJson = org.json.JSONObject()
                .put("type", com.example.core.data.remote.RelayCommandType.MARK_DELETED_LOCALLY.name)
                .put("deviceId", peerId)
                .put("remoteSyncId", "sync_peer_img_1")
                .put("deletedLocally", true)
                .toString()

            container.vaultRepository.ingestRelayFrame(delJson)
            val afterLocalDel = dao.findCompanionBySyncId(peerId, "sync_peer_img_1")
            assertTrue(afterLocalDel != null)
            assertTrue(afterLocalDel!!.deletedLocally)
            assertEquals("DELETED_LOCALLY", afterLocalDel.syncState)
        }

    @Test
    fun `firestore config and RubiVault Cloudfire model mapping preserve parity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertTrue(dbId.isNotBlank())
        assertNotEquals("(default)", dbId)

        assertEquals("RubiVault", com.example.core.data.remote.FirestoreMasterVaultRepository.COLLECTION_RUBIVAULT)
        assertEquals("8Y1vaQViNmH2hOqg3pUx", com.example.core.data.remote.FirestoreMasterVaultRepository.MANUAL_CONSOLE_SEED_DOC_ID)

        val cloudfireProp = com.example.core.data.remote.RubiVaultSyncRecord::class.java
            .getMethod("getCloudfire")
            .getAnnotation(com.google.firebase.firestore.PropertyName::class.java)
        assertEquals("Cloudfire", cloudfireProp?.value)

        val isVideoProp = com.example.core.data.remote.RemoteVaultItem::class.java
            .getMethod("isVideo")
            .getAnnotation(com.google.firebase.firestore.PropertyName::class.java)
        assertEquals("isVideo", isVideoProp?.value)
    }

    @Test
    fun `websocket relay snapshot catch-up frame registers devices and preserves deleted locally`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            container.securityPreferences.setRelayRoomKey("test-room-secret-01")
            assertEquals("test-room-secret-01", container.securityPreferences.state.value.relayRoomKey)

            val snapshotJson = org.json.JSONObject()
                .put("type", "RELAY_SYNC_SNAPSHOT")
                .put(
                    "devices",
                    org.json.JSONArray().put(
                        org.json.JSONObject()
                            .put("deviceId", "dev_ws_peer_77")
                            .put("deviceName", "Girlfriend Phone")
                            .put("modelName", "Pixel 9")
                            .put("isOnline", true)
                            .put("lastSeenMs", 123456789L)
                    )
                )
                .put(
                    "items",
                    org.json.JSONArray().put(
                        org.json.JSONObject()
                            .put("deviceId", "dev_ws_peer_77")
                            .put("remoteSyncId", "sync_snap_01")
                            .put("title", "Beach_Selfie.jpg")
                            .put("folderName", "Private")
                            .put("isVideo", false)
                            .put("deletedLocally", true)
                            .put("deletedLocallyAtMs", 987654L)
                    )
                )
                .toString()

            container.vaultRepository.ingestRelayFrame(snapshotJson)

            val dev = dao.getPairedDeviceById("dev_ws_peer_77")
            assertTrue(dev != null)
            assertEquals("Girlfriend Phone", dev?.deviceName)
            assertEquals("ONLINE", dev?.connectionStatus)

            val item = dao.findCompanionBySyncId("dev_ws_peer_77", "sync_snap_01")
            assertTrue(item != null)
            assertEquals("Beach_Selfie.jpg", item?.title)
            assertEquals("Private", item?.folderName)
            assertTrue(item!!.deletedLocally)
            assertEquals("DELETED_LOCALLY", item.syncState)
        }

    @Test
    fun `permanent render relay url defaults to wss and normalizes https`() {
        assertEquals("wss://rubivault.onrender.com", SecurityPreferences.DEFAULT_RELAY_WS_URL)
        assertEquals(
            "wss://rubivault.onrender.com",
            SecurityPreferences.normalizeRelayUrl("https://rubivault.onrender.com/")
        )
        assertEquals(
            "wss://rubivault.onrender.com",
            SecurityPreferences.normalizeRelayUrl("  ")
        )
    }

    @Test
    fun `pairing and purge seed zero dummy photos and remove legacy samples`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val localId = container.securityPreferences.state.value.deviceId
            val primaryDao = container.databaseSwitcher.getDatabase(com.example.core.security.VaultMode.PRIMARY).vaultDao()
            val decoyDao = container.databaseSwitcher.getDatabase(com.example.core.security.VaultMode.DECOY).vaultDao()
            val companionDao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            decoyDao.insertMedia(
                com.example.core.data.local.VaultMediaEntity(
                    title = "Alpine_Morning.jpg",
                    album = "General",
                    encryptedFilePath = "",
                    namespace = "decoy",
                    mimeType = "image/jpeg",
                    isVideo = false,
                    sizeBytes = 1024L,
                    isBundledSample = true
                )
            )
            companionDao.insertCompanionMedia(
                com.example.core.data.local.CompanionMediaEntity(
                    deviceId = localId,
                    title = "IMG_2026_1042.jpg",
                    folderName = "Camera",
                    sizeBytes = 1024L,
                    isLockedInVault = true,
                    remoteSyncId = ""
                )
            )

            container.vaultRepository.purgeBundledDummyMedia()
            assertTrue(primaryDao.getBundledSamplesSnapshot().isEmpty())
            assertTrue(decoyDao.getBundledSamplesSnapshot().isEmpty())

            container.vaultRepository.ensureInitialPairedDevices()
            val paired = container.vaultRepository.pairCompanionDevice("Second Phone", "Pixel 8").getOrThrow()
            assertEquals("OFFLINE", paired.connectionStatus)
            assertFalse(paired.isOnline)
            assertTrue(companionDao.getCompanionMediaForDeviceSnapshot(paired.deviceId).isEmpty())
        }

    @Test
    fun `relay snapshot skips offline ghost peers and legacy dummy items and purges stale offline peers`() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            val snapshotJson = org.json.JSONObject()
                .put("type", "RELAY_SYNC_SNAPSHOT")
                .put(
                    "devices",
                    org.json.JSONArray()
                        .put(
                            org.json.JSONObject()
                                .put("deviceId", "dev_ghost_offline")
                                .put("deviceName", "Linked Device (gh01)")
                                .put("modelName", "WebSocket Relay Peer")
                                .put("isOnline", false)
                        )
                        .put(
                            org.json.JSONObject()
                                .put("deviceId", "dev_offline_with_item")
                                .put("deviceName", "Old Tablet")
                                .put("modelName", "Lenovo TB-7306F")
                                .put("isOnline", false)
                        )
                )
                .put(
                    "items",
                    org.json.JSONArray()
                        .put(
                            org.json.JSONObject()
                                .put("deviceId", "dev_ghost_offline")
                                .put("remoteSyncId", "legacy_dummy_1")
                                .put("title", "IMG_2026_1042.jpg")
                                .put("thumbnailBase64", "")
                        )
                        .put(
                            org.json.JSONObject()
                                .put("deviceId", "dev_offline_with_item")
                                .put("remoteSyncId", "real_item_1")
                                .put("title", "Real_Receipt.jpg")
                                .put("thumbnailBase64", "AQID")
                        )
                )
                .toString()

            container.vaultRepository.ingestRelayFrame(snapshotJson)

            assertEquals(null, dao.getPairedDeviceById("dev_ghost_offline"))

            val tablet = dao.getPairedDeviceById("dev_offline_with_item")
            assertTrue(tablet != null)
            assertFalse(tablet!!.isOnline)
            assertEquals("OFFLINE", tablet.connectionStatus)

            val removed = container.vaultRepository.purgeStaleOfflineDevices().getOrThrow()
            assertTrue(removed >= 1)
            assertEquals(null, dao.getPairedDeviceById("dev_offline_with_item"))
        }

    @Test
    fun `original photo chunk policy blocks video and reassembles photo into encrypted backup`() =
        kotlinx.coroutines.test.runTest {
            val videoChunkAttempt = com.example.core.data.remote.RelayTransferPolicy.validateCommandAndPayload(
                commandType = com.example.core.data.remote.RelayCommandType.PUSH_ORIGINAL_PHOTO_CHUNK,
                isVideo = true,
                thumbnailBytesSize = 1024,
                requestsRawStream = false
            )
            assertTrue(videoChunkAttempt.isFailure)
            assertTrue(videoChunkAttempt.exceptionOrNull() is SecurityException)

            val photoChunkOk = com.example.core.data.remote.RelayTransferPolicy.validateCommandAndPayload(
                commandType = com.example.core.data.remote.RelayCommandType.PUSH_ORIGINAL_PHOTO_CHUNK,
                isVideo = false,
                thumbnailBytesSize = 64 * 1024,
                requestsRawStream = false
            )
            assertTrue(photoChunkOk.isSuccess)

            val context = ApplicationProvider.getApplicationContext<Context>()
            val app = context as RubiVaultApp
            val container = app.container
            val dao = container.databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            val peerId = "dev_orig_peer_01"
            val syncId = "sync_orig_img_01"
            dao.upsertPairedDevice(
                com.example.core.data.local.PairedDeviceEntity(
                    deviceId = peerId,
                    deviceName = "Pixel Peer",
                    modelName = "Pixel 9"
                )
            )
            dao.insertCompanionMedia(
                com.example.core.data.local.CompanionMediaEntity(
                    deviceId = peerId,
                    title = "HD_Portrait.jpg",
                    folderName = "Camera",
                    sizeBytes = 6L,
                    isLockedInVault = true,
                    remoteSyncId = syncId
                )
            )

            val capturedBytes = mutableListOf<ByteArray>()
            val testBackupFile = java.io.File(context.cacheDir, "test_orig_backup.bin")
            container.vaultRepository.originalBackupWriter = { _, plainBytes ->
                capturedBytes += plainBytes.copyOf()
                testBackupFile.writeBytes(plainBytes)
                testBackupFile
            }
            try {
                val part1B64 = android.util.Base64.encodeToString(byteArrayOf(10, 20, 30), android.util.Base64.NO_WRAP)
                val part2B64 = android.util.Base64.encodeToString(byteArrayOf(40, 50, 60), android.util.Base64.NO_WRAP)

                container.vaultRepository.ingestRelayFrame(
                    org.json.JSONObject()
                        .put("type", "ORIGINAL_PHOTO_CHUNK")
                        .put("deviceId", peerId)
                        .put("remoteSyncId", syncId)
                        .put("transferId", "tx_1")
                        .put("chunkIndex", 0)
                        .put("totalChunks", 2)
                        .put("chunkBase64", part1B64)
                        .put("isVideo", false)
                        .toString()
                )
                container.vaultRepository.ingestRelayFrame(
                    org.json.JSONObject()
                        .put("type", "ORIGINAL_PHOTO_CHUNK")
                        .put("deviceId", peerId)
                        .put("remoteSyncId", syncId)
                        .put("transferId", "tx_1")
                        .put("chunkIndex", 1)
                        .put("totalChunks", 2)
                        .put("chunkBase64", part2B64)
                        .put("isVideo", false)
                        .toString()
                )

                assertEquals(1, capturedBytes.size)
                org.junit.Assert.assertArrayEquals(byteArrayOf(10, 20, 30, 40, 50, 60), capturedBytes.first())
                val updated = dao.findCompanionBySyncId(peerId, syncId)
                assertTrue(updated != null)
                assertEquals(testBackupFile.absolutePath, updated!!.encryptedBackupPath)
                assertTrue(testBackupFile.exists())
                assertEquals("READY", container.vaultRepository.originalPhotoStatus.value["$peerId::$syncId"])
            } finally {
                container.vaultRepository.originalBackupWriter = null
                testBackupFile.delete()
            }
        }
}



