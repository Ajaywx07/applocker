package com.example.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.local.StorageDiagnostics
import com.example.core.security.SecuritySettingsState
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.IndigoPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultHomeDashboard(
    isDecoy: Boolean,
    photoCount: Int,
    videoCount: Int,
    fileCount: Int,
    folderCount: Int,
    noteCount: Int,
    trashCount: Int,
    intruderCount: Int,
    diagnostics: StorageDiagnostics?,
    securityState: SecuritySettingsState,
    onHidePhotos: () -> Unit,
    onHideVideos: () -> Unit,
    onLockFiles: () -> Unit,
    onOpenCategory: (VaultCategory) -> Unit,
    onCreateFolder: () -> Unit,
    onCreateNote: () -> Unit,
    onOpenFakePinSetup: () -> Unit,
    onToggleShakeToClose: (Boolean) -> Unit,
    onToggleFaceDownLock: (Boolean) -> Unit,
    onToggleFakeCrash: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val totalLocked = photoCount + videoCount + fileCount
    val usedLabel = formatStorageCompact(diagnostics?.totalEncryptedBytes ?: 0L)
    val accent = MaterialTheme.colorScheme.primary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Security Shield Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = accent.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .testTag("vault_hero_card")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(accent.copy(alpha = 0.20f), Color.Transparent),
                                    center = Offset(size.width * 0.92f, size.height * 0.12f),
                                    radius = size.maxDimension * 0.72f
                                )
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(EmeraldPrimary.copy(alpha = 0.12f), Color.Transparent),
                                    center = Offset(size.width * 0.10f, size.height * 0.90f),
                                    radius = size.maxDimension * 0.55f
                                )
                            )
                        }
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(accent, accent.copy(alpha = 0.65f))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isDecoy) "Storage Protected" else "Vault Protected",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "AES-256-GCM · Key v${securityState.keyVersion}",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = EmeraldPrimary.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(EmeraldPrimary)
                                    )
                                    Text(
                                        text = "LOCKED",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroMetricPill("Total Locked", "$totalLocked", Modifier.weight(1f))
                            HeroMetricPill("Used Space", usedLabel, Modifier.weight(1f))
                            HeroMetricPill("Folders", "$folderCount", Modifier.weight(1f))
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusBadgeChip(
                                label = if (securityState.flagSecureEnabled) "No Screenshot" else "Capture On",
                                active = securityState.flagSecureEnabled
                            )
                            StatusBadgeChip(
                                label = if (securityState.autoLockSeconds == 0) "Instant Lock"
                                else "Lock ${securityState.autoLockSeconds}s",
                                active = true
                            )
                            StatusBadgeChip(
                                label = if (securityState.biometricEnabled) "Biometric ON" else "Biometric OFF",
                                active = securityState.biometricEnabled
                            )
                            if (!isDecoy) {
                                StatusBadgeChip(
                                    label = if (securityState.hasDecoyPin) "Fake PIN Active" else "No Fake PIN",
                                    active = securityState.hasDecoyPin
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Quick Lock Action Row (Hide Photos, Hide Videos, Lock Files)
        item {
            SectionHeader(title = "Quick Hide & Lock")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionCard(
                    title = "Hide\nPhotos",
                    icon = Icons.Default.AddPhotoAlternate,
                    tint = accent,
                    tag = "quick_hide_photos",
                    modifier = Modifier.weight(1f),
                    onClick = onHidePhotos
                )
                QuickActionCard(
                    title = "Hide\nVideos",
                    icon = Icons.Default.VideoLibrary,
                    tint = CyanPrimary,
                    tag = "quick_hide_videos",
                    modifier = Modifier.weight(1f),
                    onClick = onHideVideos
                )
                QuickActionCard(
                    title = "Lock\nFiles",
                    icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                    tint = AmberPrimary,
                    tag = "quick_lock_files",
                    modifier = Modifier.weight(1f),
                    onClick = onLockFiles
                )
            }
        }

        // 3. Vault Bento Grid (All categories immediately visible)
        item {
            SectionHeader(title = "Your Private Vault")
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoVaultTile(
                        title = "Photos Vault",
                        subtitle = "$photoCount hidden",
                        icon = Icons.Default.PhotoLibrary,
                        tint = accent,
                        tag = "bento_photos",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.ALL_PHOTOS) }
                    )
                    BentoVaultTile(
                        title = "Videos Vault",
                        subtitle = "$videoCount hidden",
                        icon = Icons.Default.VideoLibrary,
                        tint = CyanPrimary,
                        tag = "bento_videos",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.VIDEOS) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoVaultTile(
                        title = "Locked Files",
                        subtitle = "$fileCount PDFs/Docs",
                        icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                        tint = AmberPrimary,
                        tag = "bento_files",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.FILES) }
                    )
                    BentoVaultTile(
                        title = "Private Folders",
                        subtitle = "$folderCount albums",
                        icon = Icons.Default.Folder,
                        tint = IndigoPrimary,
                        tag = "bento_folders",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.FOLDERS) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoVaultTile(
                        title = "Hidden Notes",
                        subtitle = "$noteCount encrypted",
                        icon = Icons.Default.Note,
                        tint = EmeraldPrimary,
                        tag = "bento_notes",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.NOTES) }
                    )
                    BentoVaultTile(
                        title = "Recycle Bin",
                        subtitle = "$trashCount in trash",
                        icon = Icons.Default.Delete,
                        tint = MaterialTheme.colorScheme.error,
                        tag = "bento_trash",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenCategory(VaultCategory.TRASH) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onCreateFolder,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_new_folder_btn")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Folder", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onCreateNote,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_new_note_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Note", maxLines = 1)
                    }
                }
            }
        }

        // 4. Fake Password (Decoy Vault) Spotlight Card (Primary Mode only)
        if (!isDecoy) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = (if (securityState.hasDecoyPin) EmeraldPrimary else AmberPrimary).copy(alpha = 0.4f),
                            shape = RoundedCornerShape(22.dp)
                        )
                        .testTag("fake_password_spotlight_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AmberPrimary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        tint = AmberPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Fake Password (Decoy Vault)",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (securityState.hasDecoyPin) {
                                            "Active · Separate fake vault ready on '=' trigger"
                                        } else {
                                            "Set a decoy PIN to open a harmless empty vault"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onOpenFakePinSetup,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (securityState.hasDecoyPin) MaterialTheme.colorScheme.primaryContainer else AmberPrimary,
                                contentColor = if (securityState.hasDecoyPin) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFF1A1200)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("home_setup_fake_pin_btn")
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (securityState.hasDecoyPin) "Change or Disable Fake Password"
                                else "Set Fake Password Now",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 5. Advanced Controls & Privacy Suite (directly toggleable on Dashboard)
        item {
            SectionHeader(title = "Advanced Controls")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    DashboardControlToggle(
                        title = "Shake-to-Close Vault",
                        subtitle = "Shake phone to instantly return to Calculator",
                        icon = Icons.Default.Vibration,
                        tint = CyanPrimary,
                        checked = securityState.shakeToCloseEnabled,
                        onCheckedChange = onToggleShakeToClose
                    )
                    DashboardControlToggle(
                        title = "Face-Down Auto-Lock",
                        subtitle = "Flip screen down to immediately lock vault",
                        icon = Icons.Default.ScreenLockPortrait,
                        tint = IndigoPrimary,
                        checked = securityState.faceDownAutoLockEnabled,
                        onCheckedChange = onToggleFaceDownLock
                    )
                    DashboardControlToggle(
                        title = "Fake Crash Screen",
                        subtitle = "Show fake crash alert after 3 wrong PIN tries",
                        icon = Icons.Default.Warning,
                        tint = AmberPrimary,
                        checked = securityState.fakeCrashEnabled,
                        onCheckedChange = onToggleFakeCrash
                    )
                }
            }
        }

        // 6. Shortcuts for Backup, Intruder Log, Disguise & Full Settings Hub
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onExportBackup,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("home_backup_btn")
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("home_open_settings_btn")
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (intruderCount > 0) "Alerts ($intruderCount)" else "Security",
                        maxLines = 1
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpenSettings() }
                    .testTag("home_all_settings_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = accent
                        )
                        Column {
                            Text(
                                text = "All Advanced Settings",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Disguise icon (${securityState.activeAlias.label}) · Themes · PINs · Key Rotation",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 2.dp)
    )
}

@Composable
private fun HeroMetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatusBadgeChip(label: String, active: Boolean) {
    val bg = if (active) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (active) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = bg
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    icon: ImageVector,
    tint: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, tint.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                minLines = 2,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun BentoVaultTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DashboardControlToggle(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            }
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatStorageCompact(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> "${(bytes / 1024L).coerceAtLeast(if (bytes > 0L) 1L else 0L)} KB"
    }
}
