package com.example.core.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.AnyRes
import androidx.annotation.DrawableRes
import com.example.R
import com.example.core.calculator.PinRouter
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class VaultMode(val namespace: String) {
    PRIMARY("vault_primary"),
    DECOY("vault_decoy")
}

enum class BiometricTargetMode(val label: String) {
    PRIMARY("Real Vault"),
    DECOY("Fake Vault")
}

enum class AliasGroup { NEUTRAL, PERSONAL }

enum class LauncherAliasOption(
    val label: String,
    val subtitle: String,
    val classNameSuffix: String,
    val group: AliasGroup,
    @param:DrawableRes val previewResId: Int,
    @param:AnyRes val mipmapResId: Int
) {
    // 5 Neutral / Calculator Icons
    CALCULATOR(
        label = "Calculator",
        subtitle = "Standard CalcVault ruby calculator",
        classNameSuffix = ".CalculatorAlias",
        group = AliasGroup.NEUTRAL,
        previewResId = R.drawable.ic_rubivault_fg_1797768367625,
        mipmapResId = R.mipmap.ic_launcher
    ),
    SCICALC(
        label = "SciCalc",
        subtitle = "Deep indigo fx scientific disguise",
        classNameSuffix = ".SciCalcAlias",
        group = AliasGroup.NEUTRAL,
        previewResId = R.drawable.ic_alias_scicalc_img,
        mipmapResId = R.mipmap.ic_alias_scicalc
    ),
    MATHPAD(
        label = "MathPad",
        subtitle = "Minimal emerald arithmetic grid",
        classNameSuffix = ".MathPadAlias",
        group = AliasGroup.NEUTRAL,
        previewResId = R.drawable.ic_alias_mathpad_img,
        mipmapResId = R.mipmap.ic_alias_mathpad
    ),
    WEATHER(
        label = "Weather",
        subtitle = "Sky forecast utility icon",
        classNameSuffix = ".WeatherAlias",
        group = AliasGroup.NEUTRAL,
        previewResId = R.drawable.ic_alias_weather_img,
        mipmapResId = R.mipmap.ic_alias_weather
    ),
    NOTES(
        label = "Notes",
        subtitle = "Warm amber minimalist notepad",
        classNameSuffix = ".NotesAlias",
        group = AliasGroup.NEUTRAL,
        previewResId = R.drawable.ic_alias_notes_img,
        mipmapResId = R.mipmap.ic_alias_notes
    ),

    // 5 Custom / Girlfriend-Focused Icons
    GF_SMILE(
        label = "Memories",
        subtitle = "Warm smile portrait",
        classNameSuffix = ".GfSmileAlias",
        group = AliasGroup.PERSONAL,
        previewResId = R.drawable.ic_alias_gf_smile_img,
        mipmapResId = R.mipmap.ic_alias_gf_smile
    ),
    GF_CASUAL(
        label = "Photos",
        subtitle = "Purple tee candid portrait",
        classNameSuffix = ".GfCasualAlias",
        group = AliasGroup.PERSONAL,
        previewResId = R.drawable.ic_alias_gf_casual_img,
        mipmapResId = R.mipmap.ic_alias_gf_casual
    ),
    GF_CLASSIC(
        label = "Albums",
        subtitle = "Monochrome saree portrait",
        classNameSuffix = ".GfClassicAlias",
        group = AliasGroup.PERSONAL,
        previewResId = R.drawable.ic_alias_gf_classic_img,
        mipmapResId = R.mipmap.ic_alias_gf_classic
    ),
    GF_FESTIVE(
        label = "Moments",
        subtitle = "Red & black saree smile",
        classNameSuffix = ".GfFestiveAlias",
        group = AliasGroup.PERSONAL,
        previewResId = R.drawable.ic_alias_gf_festive_img,
        mipmapResId = R.mipmap.ic_alias_gf_festive
    ),
    GF_COUPLE(
        label = "Sweetheart",
        subtitle = "Couple forehead kiss portrait",
        classNameSuffix = ".GfCoupleAlias",
        group = AliasGroup.PERSONAL,
        previewResId = R.drawable.ic_alias_gf_couple_img,
        mipmapResId = R.mipmap.ic_alias_gf_couple
    )
}

data class SecuritySettingsState(
    val hasPrimaryPin: Boolean = false,
    val hasDecoyPin: Boolean = false,
    val requireCurrentPinToChange: Boolean = true,
    val biometricEnabled: Boolean = false,
    val biometricTarget: BiometricTargetMode = BiometricTargetMode.PRIMARY,
    val autoLockSeconds: Int = 0, // 0 = Instant on background, 30, 60, 300
    val trashRetentionDays: Int = 30, // 7, 14, 30, 0 = Never
    val thumbnailQualityPx: Int = 720, // 400, 720, 1080
    val gridColumns: Int = 3, // 2, 3, 4
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPreset: AccentPreset = AccentPreset.RUBY,
    val activeAlias: LauncherAliasOption = LauncherAliasOption.CALCULATOR,
    val fakeCrashEnabled: Boolean = false,
    val shakeToCloseEnabled: Boolean = false,
    val faceDownAutoLockEnabled: Boolean = false,
    val intruderAlertEnabled: Boolean = true,
    val duressWipeEnabled: Boolean = false,
    val requirePinForSettings: Boolean = false,
    val flagSecureEnabled: Boolean = true,
    val deviceId: String = "",
    val deviceDisplayName: String = "",
    val keyVersion: Int = 1,
    val lastKeyRotationMs: Long = 0L,
    val autoSyncOnLockEnabled: Boolean = true,
    val masterExclusionRetainRemote: Boolean = true,
    val relayServerUrl: String = SecurityPreferences.DEFAULT_RELAY_WS_URL,
    val relayRoomKey: String = SecurityPreferences.DEFAULT_RELAY_ROOM_KEY,
    val lastRelaySyncMs: Long = 0L
)

/**
 * Manages hashed credentials and modular stealth/vault preferences.
 * Master PIN is fixed in PinRouter and never stored or exposed in preferences.
 */
class SecurityPreferences(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<SecuritySettingsState> = _state.asStateFlow()

    init {
        val editor = prefs.edit()
        var dirty = false
        if (prefs.getString(KEY_DEVICE_ID, null).isNullOrBlank()) {
            val id = "dev_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            editor.putString(KEY_DEVICE_ID, id)
            dirty = true
        }
        if (!prefs.getBoolean(KEY_RELAY_MIGRATED_RENDER, false)) {
            val existingUrl = prefs.getString(KEY_RELAY_SERVER_URL, null)
            if (existingUrl.isNullOrBlank() || existingUrl == LEGACY_BRIDGE_WS_URL) {
                editor.putString(KEY_RELAY_SERVER_URL, DEFAULT_RELAY_WS_URL)
            }
            editor.putBoolean(KEY_RELAY_MIGRATED_RENDER, true)
            dirty = true
        }
        if (dirty) {
            editor.apply()
            refresh()
        }
    }

    private fun loadState(): SecuritySettingsState {
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name)
        val accentName = prefs.getString(KEY_ACCENT_PRESET, AccentPreset.RUBY.name)
        val aliasName = prefs.getString(KEY_ALIAS, LauncherAliasOption.CALCULATOR.name)
        val bioTargetName = prefs.getString(KEY_BIOMETRIC_TARGET, BiometricTargetMode.PRIMARY.name)
        val defaultModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
            .trim()
            .ifBlank { "Android Device" }
            .take(60)
        return SecuritySettingsState(
            hasPrimaryPin = !prefs.getString(KEY_PRIMARY_PIN_HASH, null).isNullOrBlank(),
            hasDecoyPin = !prefs.getString(KEY_DECOY_PIN_HASH, null).isNullOrBlank(),
            requireCurrentPinToChange = prefs.getBoolean(KEY_REQUIRE_CURRENT_PIN, true),
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false),
            biometricTarget = BiometricTargetMode.entries.firstOrNull { it.name == bioTargetName }
                ?: BiometricTargetMode.PRIMARY,
            autoLockSeconds = prefs.getInt(KEY_AUTO_LOCK_SECONDS, 0),
            trashRetentionDays = prefs.getInt(KEY_TRASH_RETENTION_DAYS, 30),
            thumbnailQualityPx = prefs.getInt(KEY_THUMBNAIL_QUALITY_PX, 720),
            gridColumns = prefs.getInt(KEY_GRID_COLUMNS, 3).coerceIn(2, 4),
            themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.DARK,
            accentPreset = AccentPreset.entries.firstOrNull { it.name == accentName } ?: AccentPreset.RUBY,
            activeAlias = LauncherAliasOption.entries.firstOrNull { it.name == aliasName }
                ?: LauncherAliasOption.CALCULATOR,
            fakeCrashEnabled = prefs.getBoolean(KEY_FAKE_CRASH, false),
            shakeToCloseEnabled = prefs.getBoolean(KEY_SHAKE_TO_CLOSE, false),
            faceDownAutoLockEnabled = prefs.getBoolean(KEY_FACE_DOWN_LOCK, false),
            intruderAlertEnabled = prefs.getBoolean(KEY_INTRUDER_ALERT, true),
            duressWipeEnabled = prefs.getBoolean(KEY_DURESS_WIPE, false),
            requirePinForSettings = prefs.getBoolean(KEY_REQUIRE_PIN_FOR_SETTINGS, false),
            flagSecureEnabled = prefs.getBoolean(KEY_FLAG_SECURE, true),
            deviceId = prefs.getString(KEY_DEVICE_ID, "") ?: "",
            deviceDisplayName = prefs.getString(KEY_DEVICE_DISPLAY_NAME, defaultModel) ?: defaultModel,
            keyVersion = prefs.getInt(KEY_KEY_VERSION, 1),
            lastKeyRotationMs = prefs.getLong(KEY_LAST_KEY_ROTATION_MS, 0L),
            autoSyncOnLockEnabled = prefs.getBoolean(KEY_AUTO_SYNC_ON_LOCK, true),
            masterExclusionRetainRemote = prefs.getBoolean(KEY_MASTER_EXCLUSION_RETAIN, true),
            relayServerUrl = normalizeRelayUrl(
                prefs.getString(KEY_RELAY_SERVER_URL, DEFAULT_RELAY_WS_URL).orEmpty()
            ),
            relayRoomKey = prefs.getString(KEY_RELAY_ROOM_KEY, DEFAULT_RELAY_ROOM_KEY)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_RELAY_ROOM_KEY,
            lastRelaySyncMs = prefs.getLong(KEY_LAST_RELAY_SYNC_MS, 0L)
        )
    }

    private fun refresh() {
        _state.value = loadState()
    }

    fun verifyPrimaryPin(pin: String): Boolean =
        PinHasher.verifyPin(pin, prefs.getString(KEY_PRIMARY_PIN_HASH, null))

    fun verifyDecoyPin(pin: String): Boolean =
        PinHasher.verifyPin(pin, prefs.getString(KEY_DECOY_PIN_HASH, null))

    fun setPrimaryPin(newPin: String) {
        prefs.edit().putString(KEY_PRIMARY_PIN_HASH, PinHasher.hashPin(newPin)).apply()
        refresh()
    }

    fun setDecoyPin(newPin: String) {
        prefs.edit().putString(KEY_DECOY_PIN_HASH, PinHasher.hashPin(newPin)).apply()
        refresh()
    }

    fun clearDecoyPin() {
        prefs.edit().remove(KEY_DECOY_PIN_HASH).apply()
        refresh()
    }

    fun setRequireCurrentPinToChange(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_CURRENT_PIN, required).apply()
        refresh()
    }

    fun setBiometricConfig(enabled: Boolean, target: BiometricTargetMode) {
        prefs.edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
            .putString(KEY_BIOMETRIC_TARGET, target.name)
            .apply()
        refresh()
    }

    fun setAutoLockSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_SECONDS, seconds).apply()
        refresh()
    }

    fun setTrashRetentionDays(days: Int) {
        prefs.edit().putInt(KEY_TRASH_RETENTION_DAYS, days).apply()
        refresh()
    }

    fun setThumbnailQualityPx(px: Int) {
        prefs.edit().putInt(KEY_THUMBNAIL_QUALITY_PX, px).apply()
        refresh()
    }

    fun setGridColumns(columns: Int) {
        prefs.edit().putInt(KEY_GRID_COLUMNS, columns.coerceIn(2, 4)).apply()
        refresh()
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        refresh()
    }

    fun setAccentPreset(accent: AccentPreset) {
        prefs.edit().putString(KEY_ACCENT_PRESET, accent.name).apply()
        refresh()
    }

    fun setAlias(alias: LauncherAliasOption) {
        prefs.edit().putString(KEY_ALIAS, alias.name).commit()
        refresh()
    }

    fun setFakeCrashEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FAKE_CRASH, enabled).apply()
        refresh()
    }

    fun setShakeToCloseEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHAKE_TO_CLOSE, enabled).apply()
        refresh()
    }

    fun setFaceDownAutoLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FACE_DOWN_LOCK, enabled).apply()
        refresh()
    }

    fun setIntruderAlertEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INTRUDER_ALERT, enabled).apply()
        refresh()
    }

    fun setDuressWipeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DURESS_WIPE, enabled).apply()
        refresh()
    }

    fun setRequirePinForSettings(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_PIN_FOR_SETTINGS, required).apply()
        refresh()
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
        refresh()
    }

    fun recordKeyRotation(newVersion: Int) {
        prefs.edit()
            .putInt(KEY_KEY_VERSION, newVersion)
            .putLong(KEY_LAST_KEY_ROTATION_MS, System.currentTimeMillis())
            .apply()
        refresh()
    }

    fun isPinColliding(candidate: String, exclude: String): Boolean {
        if (PinRouter.isFixedMasterPin(candidate)) return true
        if (exclude != "PRIMARY" && verifyPrimaryPin(candidate)) return true
        if (exclude != "DECOY" && verifyDecoyPin(candidate)) return true
        return false
    }

    fun setAutoSyncOnLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC_ON_LOCK, enabled).apply()
        refresh()
    }

    fun setMasterExclusionRetainRemote(retain: Boolean) {
        prefs.edit().putBoolean(KEY_MASTER_EXCLUSION_RETAIN, retain).apply()
        refresh()
    }

    fun setRelayServerUrl(url: String) {
        val cleaned = normalizeRelayUrl(url)
        prefs.edit().putString(KEY_RELAY_SERVER_URL, cleaned).apply()
        refresh()
    }

    fun setRelayRoomKey(roomKey: String) {
        val cleaned = roomKey.trim().replace(Regex("[^a-zA-Z0-9_\\-:.]"), "_").take(96)
            .ifBlank { DEFAULT_RELAY_ROOM_KEY }
        prefs.edit().putString(KEY_RELAY_ROOM_KEY, cleaned).apply()
        refresh()
    }

    fun recordRelaySync(timestampMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_RELAY_SYNC_MS, timestampMs).apply()
        refresh()
    }

    companion object {
        const val DEFAULT_RELAY_WS_URL = "wss://rubivault.onrender.com"
        const val LEGACY_BRIDGE_WS_URL = "wss://relay.calcvault.internal/ws"
        const val DEFAULT_RELAY_ROOM_KEY = "rubivault-main-room"

        fun normalizeRelayUrl(raw: String): String {
            var cleaned = raw.trim().trimEnd('/')
            if (cleaned.isBlank()) return DEFAULT_RELAY_WS_URL
            if (cleaned.startsWith("https://", ignoreCase = true)) {
                cleaned = "wss://" + cleaned.substring(8)
            } else if (cleaned.startsWith("http://", ignoreCase = true)) {
                cleaned = "ws://" + cleaned.substring(7)
            }
            return cleaned
        }

        private const val PREFS_NAME = "rubivault_security_config"
        private const val KEY_PRIMARY_PIN_HASH = "primary_pin_hash"
        private const val KEY_DECOY_PIN_HASH = "decoy_pin_hash"
        private const val KEY_REQUIRE_CURRENT_PIN = "require_current_pin"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BIOMETRIC_TARGET = "biometric_target"
        private const val KEY_AUTO_LOCK_SECONDS = "auto_lock_seconds"
        private const val KEY_TRASH_RETENTION_DAYS = "trash_retention_days"
        private const val KEY_THUMBNAIL_QUALITY_PX = "thumbnail_quality_px"
        private const val KEY_GRID_COLUMNS = "grid_columns"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT_PRESET = "accent_preset"
        private const val KEY_ALIAS = "active_alias"
        private const val KEY_FAKE_CRASH = "fake_crash_enabled"
        private const val KEY_SHAKE_TO_CLOSE = "shake_to_close_enabled"
        private const val KEY_FACE_DOWN_LOCK = "face_down_lock_enabled"
        private const val KEY_INTRUDER_ALERT = "intruder_alert_enabled"
        private const val KEY_DURESS_WIPE = "duress_wipe"
        private const val KEY_REQUIRE_PIN_FOR_SETTINGS = "require_pin_for_settings"
        private const val KEY_FLAG_SECURE = "flag_secure_enabled"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_DISPLAY_NAME = "device_display_name"
        private const val KEY_KEY_VERSION = "key_version"
        private const val KEY_LAST_KEY_ROTATION_MS = "last_key_rotation_ms"
        private const val KEY_AUTO_SYNC_ON_LOCK = "auto_sync_on_lock_enabled"
        private const val KEY_MASTER_EXCLUSION_RETAIN = "master_exclusion_retain_remote"
        private const val KEY_RELAY_SERVER_URL = "relay_server_url"
        private const val KEY_RELAY_ROOM_KEY = "relay_room_key"
        private const val KEY_RELAY_MIGRATED_RENDER = "relay_migrated_render_v1"
        private const val KEY_LAST_RELAY_SYNC_MS = "last_relay_sync_ms"
    }
}
