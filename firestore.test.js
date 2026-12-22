const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_rubivault_1";
const BOB_UID = "bob_rubivault_2";
const DEVICE_A = "dev_pixel_9_a";
const DEVICE_B = "dev_tab_s10_b";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function makeDevicePayload(uid, deviceId, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    deviceId,
    displayName: "Pixel 9 Pro",
    platformInfo: "Android 16 / API 36",
    consentGranted: true,
    removePublicCopyDefault: false,
    keyVersion: 1,
    vaultCount: 0,
    createdAt: now,
    updatedAt: now,
  };
}

function makeVaultItemPayload(uid, deviceId, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    deviceId,
    title: "receipt_2026_12.jpg",
    mimeType: "image/jpeg",
    sizeBytes: 245120,
    cipherAlgo: "AES-256-GCM",
    keyVersion: 1,
    folderNamespace: `vault_remote/${deviceId}`,
    sourceType: "REMOTE_SCOPED_LOCK",
    removedFromPublicGallery: true,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users cannot read or write devices or vault items", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A).set(
      makeDevicePayload(ALICE_UID, DEVICE_A)
    )
  );
});

test("Owner can register device, update consent/keyVersion, and cannot mutate createdAt or add ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const deviceRef = aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A);
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(deviceRef.set(makeDevicePayload(ALICE_UID, DEVICE_A, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("devices").get());

  // Valid partial update
  await assertSucceeds(
    deviceRef.update({
      consentGranted: false,
      keyVersion: 2,
      vaultCount: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field on update
  await assertFails(
    deviceRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    deviceRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user access to devices and vault_items is strictly denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDeviceRef = aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A);
  await assertSucceeds(aliceDeviceRef.set(makeDevicePayload(ALICE_UID, DEVICE_A)));

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A).update({
      consentGranted: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Vault items enforce strict per-device folderNamespace isolation and parent existence", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const deviceARef = aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A);

  // Reject orphan write before parent device exists
  await assertFails(
    deviceARef.collection("vault_items").doc("item_1").set(
      makeVaultItemPayload(ALICE_UID, DEVICE_A)
    )
  );

  await assertSucceeds(deviceARef.set(makeDevicePayload(ALICE_UID, DEVICE_A)));

  // Reject cross-device namespace contamination
  const contaminated = makeVaultItemPayload(ALICE_UID, DEVICE_A);
  contaminated.folderNamespace = `vault_remote/${DEVICE_B}`;
  await assertFails(deviceARef.collection("vault_items").doc("item_bad").set(contaminated));

  // Valid isolated item succeeds
  await assertSucceeds(
    deviceARef.collection("vault_items").doc("item_1").set(
      makeVaultItemPayload(ALICE_UID, DEVICE_A)
    )
  );

  // Reject @DocumentId `id` inside payload
  const withId = makeVaultItemPayload(ALICE_UID, DEVICE_A);
  withId.id = "item_2";
  await assertFails(deviceARef.collection("vault_items").doc("item_2").set(withId));

  // List matches repository query
  await assertSucceeds(deviceARef.collection("vault_items").get());
});

test("Gallery requests start PENDING and lock permanently on terminal LOCKED/DECLINED state", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const deviceARef = aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A);
  await assertSucceeds(deviceARef.set(makeDevicePayload(ALICE_UID, DEVICE_A)));

  const reqRef = deviceARef.collection("gallery_requests").doc("req_1");
  const now = new Date(Date.now() - 5000);
  await assertSucceeds(
    reqRef.set({
      userId: ALICE_UID,
      targetDeviceId: DEVICE_A,
      requestLabel: "Travel backup thumbnails",
      status: "PENDING",
      removePublicCopy: true,
      selectedCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    reqRef.update({
      status: "LOCKED",
      selectedCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state locking
  await assertFails(
    reqRef.update({
      status: "PENDING",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("RubiVault collection enforces userId isolation, Cloudfire string field, and query parity", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Unauthenticated read/write must fail
  await assertFails(unauthDb.collection("RubiVault").where("userId", "==", ALICE_UID).get());
  await assertFails(
    unauthDb.collection("RubiVault").doc("device_dev1").set({
      userId: ALICE_UID,
      deviceId: DEVICE_A,
      Cloudfire: "LOCKED | Camera | test.jpg",
      syncStatus: "SYNCED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Authenticated owner create with valid Cloudfire field succeeds
  const docRef = aliceDb.collection("RubiVault").doc(`item_${DEVICE_A}_sync1`);
  await assertSucceeds(
    docRef.set({
      userId: ALICE_UID,
      deviceId: DEVICE_A,
      remoteSyncId: "sync1",
      mediaTitle: "secret.jpg",
      folderName: "Camera",
      Cloudfire: "LOCKED | Camera | secret.jpg",
      syncStatus: "SYNCED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid update preserving createdAt succeeds
  await assertSucceeds(
    docRef.update({
      userId: ALICE_UID,
      deviceId: DEVICE_A,
      remoteSyncId: "sync1",
      mediaTitle: "secret.jpg",
      folderName: "Camera",
      Cloudfire: "DELETED_LOCALLY | Camera | secret.jpg",
      syncStatus: "DELETED_LOCALLY",
      createdAt: now,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Filtered query matches Kotlin observeRubiVaultEntries()
  await assertSucceeds(aliceDb.collection("RubiVault").where("userId", "==", ALICE_UID).get());

  // Unfiltered list query or cross-user read/write fails
  await assertFails(aliceDb.collection("RubiVault").get());
  await assertFails(bobDb.collection("RubiVault").doc(`item_${DEVICE_A}_sync1`).get());
  await assertFails(bobDb.collection("RubiVault").where("userId", "==", ALICE_UID).get());
});

