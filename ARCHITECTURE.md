# RubiVault Architecture & Compatibility Notes

## Module / Package Layout
- `com.example.core.calculator` — `ExpressionEvaluator`, `PinRouter`, `UnitConverter`
- `com.example.core.security` — `PinHasher` (salted PBKDF2-SHA256), `CryptoVaultManager` (Android Keystore AES-256-GCM, versioned keys, strict namespace isolation), `SecureActivityGuard` (`FLAG_SECURE` + bitmap/buffer wipe), `BiometricAuthHelper`, `AliasManager`, `SecurityPreferences`
- `com.example.core.data.local` — Isolated Room databases (`rubivault_primary.db`, `rubivault_decoy.db`, `rubivault_calc_history.db`, and per-device `rubivault_device_<id>.db`) via `VaultDatabaseSwitcher` and `VaultRepository`
- `com.example.core.data.remote` — `RemoteVaultSyncRepository` contract and `FirestoreMasterVaultRepository` (TLS-backed Cloud Firestore scoped under `/users/{uid}/devices/{deviceId}/...` with `firestore.rules` enforcement)
- `com.example.ui.calculator` — Disguised scientific calculator, unit converter, history sheet, and first-time PIN setup flow
- `com.example.ui.vault` — `VaultActivity` (`FLAG_SECURE`, `excludeFromRecents`, `finishAndRemoveTask` on pause/Home), gallery, trash, viewer, settings PIN gate, and modular `SettingsHubScreen`
- `com.example.ui.master` — Opt-in Google Sign-In (`CredentialManager`) Linked Devices console with per-device namespace inspection

## Legacy OS & Platform Limits
- **Scoped Storage (Android 10+ / API 29+)**: Broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`) are intentionally omitted. Media imports use the zero-permission Android Photo Picker (`PickMultipleVisualMedia`). Removing originals from the public gallery requires user-confirmed system requests (`MediaStore.createDeleteRequest` on API 30+).
- **Activity Alias Icon Switching (OEM Launchers)**: `AliasManager` toggles `<activity-alias>` components with `DONT_KILL_APP`. Some OEM launchers (One UI, MIUI/HyperOS, ColorOS) delay icon refresh until returning to Home or briefly reset the launcher drawer cache.
- **Background Hygiene & Recents**: `VaultActivity` uses `FLAG_SECURE`, `excludeFromRecents="true"`, and a separate `taskAffinity`. On Android 12–17, `finishAndRemoveTask()` removes the vault task immediately so recents always land on the disguised Calculator.

## Emulator Test Checklist (Android 10, 13, 15, 16/17)
- **Android 10 (API 29)**: Verify calculator scientific ops + unit converter; verify Photo Picker fallback opens cleanly with 0 storage permissions; confirm `FLAG_SECURE` blocks screenshots/recents thumbnail in `VaultActivity`.
- **Android 13 (API 33)**: Verify `BiometricPrompt` binds accurately to Primary vs Decoy mode; verify `activity-alias` toggle updates launcher label without crashing; verify `onPause()` wipes decrypted bitmaps from memory.
- **Android 15 (API 35)**: Verify edge-to-edge `WindowInsets.safeDrawing` insets on calculator keypad, converter, and vault grids; verify Back gesture inside Viewer/Settings/Master Console returns to parent screen and exits vault cleanly.
- **Android 16/17 (API 36/37)**: Verify single-option `GetCredentialRequest` Google Sign-In sheet stays responsive in the Master Console; verify `firestore.rules` enforce cross-user & cross-device `folderNamespace` isolation; verify key rotation re-encrypts blobs cleanly and orphan cleanup leaves zero stale `.rvenc` files.
