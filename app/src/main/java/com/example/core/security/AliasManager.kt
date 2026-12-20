package com.example.core.security

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches launcher activity-alias components to disguise the app label/icon.
 *
 * OEM Launcher Note:
 * Some OEM launchers (Samsung One UI, Xiaomi MIUI/HyperOS, Oppo ColorOS) cache icons
 * briefly or return the user to Home when the active LAUNCHER component is disabled.
 * Applying DONT_KILL_APP prevents an immediate process crash, and changes appear once
 * the launcher refreshes its package cache.
 */
object AliasManager {

    fun switchLauncherAlias(context: Context, selected: LauncherAliasOption) {
        val pm = context.packageManager
        val pkg = context.packageName
        // Enable selected first, then disable all others so launcher always retains a valid entry point
        val selectedComponent = ComponentName(pkg, "$pkg${selected.classNameSuffix}")
        runCatching {
            pm.setComponentEnabledSetting(
                selectedComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        LauncherAliasOption.entries.forEach { alias ->
            if (alias != selected) {
                val componentName = ComponentName(pkg, "$pkg${alias.classNameSuffix}")
                runCatching {
                    pm.setComponentEnabledSetting(
                        componentName,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }
}
