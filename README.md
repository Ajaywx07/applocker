# RubiVault

Android scientific calculator & unit converter with an encrypted local vault (Kotlin, Jetpack Compose, Material 3, Room, Android Keystore AES-256-GCM).

## Build APK Automatically on GitHub Actions

This repository includes `.github/workflows/build-apk.yml`, which automatically builds an installable Android APK on every push to `main`/`master` or manual trigger.

### Download the Debug APK
1. Open your repository on GitHub.
2. Go to the **Actions** tab.
3. Click the latest **Build RubiVault Android APK** workflow run.
4. Under **Artifacts**, download **`RubiVault-debug-apk`**.
5. Extract the ZIP and install `app-debug.apk` on your Android phone.

### Optional: Build a Signed Release APK & AAB
To build a Play-ready signed release APK and AAB in GitHub Actions, add these **Repository Secrets** (`Settings -> Secrets and variables -> Actions`):
- `KEYSTORE_BASE64`: Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Upload key password

When all three secrets are present, the workflow automatically uploads:
- `RubiVault-release-apk` (`app-release.apk`)
- `RubiVault-release-aab` (`app-release.aab`)

## Local Build Requirements
- JDK 17+
- Android SDK (compileSdk 37, minSdk 24)
- Run `./gradlew :app:assembleDebug` (after decoding `debug.keystore.base64` to `debug.keystore` if needed)
