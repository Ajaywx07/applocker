package com.example.core.security

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Process
import android.util.Log
import com.example.MainActivity

/**
 * Result of switching the Android launcher <activity-alias>.
 */
data class AliasSwitchResult(
    val selected: LauncherAliasOption,
    val success: Boolean,
    val enabledComponentClassName: String?,
    val activeLauncherCount: Int,
    val disabledCount: Int,
    val launcherCacheQueried: Boolean,
    val errorMessage: String? = null
)

/**
 * Switches Android <activity-alias> components to disguise the app launcher icon and label.
 *
 * Crucial Implementation Detail:
 * `app/build.gradle.kts` sets `namespace = "com.example"` while `applicationId` is unique
 * (`com.aistudio.rubivault.m7q9kx`). Android's manifest merger resolves relative manifest names
 * like `.CalculatorAlias` under `namespace` (`com.example.CalculatorAlias`), whereas
 * `context.packageName` returns `applicationId` (`com.aistudio.rubivault.m7q9kx`).
 * Therefore `ComponentName` MUST use `ComponentName(context.packageName, "com.example.<Alias>")`.
 *
 * OEM Launcher Behavior:
 * - Enabling the new alias BEFORE disabling the old alias prevents launchers from dropping the
 *   home screen shortcut during transition.
 * - `PackageManager.DONT_KILL_APP` prevents Android from force-closing the active UI.
 * - Querying `LauncherApps` / `queryIntentActivities` right after the switch encourages system
 *   icon caches to refresh; some OEM launchers (MIUI/HyperOS, One UI, ColorOS) still apply
 *   their own icon cache debounce of a few seconds or until returning to Home.
 */
object AliasManager {

    private const val TAG = "AliasManager"

    private val manifestNamespace: String by lazy {
        MainActivity::class.java.`package`?.name ?: "com.example"
    }

    fun resolveComponentName(
        context: Context,
        alias: LauncherAliasOption
    ): ComponentName {
        val pm = context.packageManager
        val pkg = context.packageName
        val namespacedComponent = ComponentName(pkg, "$manifestNamespace${alias.classNameSuffix}")
        if (hasActivityComponent(pm, namespacedComponent)) {
            return namespacedComponent
        }
        val appIdComponent = ComponentName(pkg, "$pkg${alias.classNameSuffix}")
        if (appIdComponent != namespacedComponent && hasActivityComponent(pm, appIdComponent)) {
            return appIdComponent
        }
        return namespacedComponent
    }

    fun switchLauncherAlias(
        context: Context,
        selected: LauncherAliasOption
    ): AliasSwitchResult {
        val appContext = context.applicationContext ?: context
        val pm = appContext.packageManager
        val pkg = appContext.packageName

        val resolvedMap = LauncherAliasOption.entries.associateWith { alias ->
            resolveComponentName(appContext, alias)
        }
        val selectedComponent = resolvedMap.getValue(selected)

        // 1. Enable the chosen alias FIRST so the package always has an active LAUNCHER entry.
        val enableError = runCatching {
            val currentState = pm.getComponentEnabledSetting(selectedComponent)
            if (currentState != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(
                    selectedComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }.exceptionOrNull()

        if (enableError != null) {
            Log.e(TAG, "Failed to enable launcher alias ${selectedComponent.className}", enableError)
            return AliasSwitchResult(
                selected = selected,
                success = false,
                enabledComponentClassName = null,
                activeLauncherCount = countEnabledAliases(pm, resolvedMap),
                disabledCount = 0,
                launcherCacheQueried = false,
                errorMessage = enableError.localizedMessage ?: "Failed to enable ${selected.label}"
            )
        }

        // 2. Disable every other alias explicitly so only 1 LAUNCHER component stays active.
        var disabledCount = 0
        var disableFailure: Throwable? = null
        LauncherAliasOption.entries.forEach { alias ->
            if (alias != selected) {
                val otherComponent = resolvedMap.getValue(alias)
                val res = runCatching {
                    val currentState = pm.getComponentEnabledSetting(otherComponent)
                    if (currentState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                        pm.setComponentEnabledSetting(
                            otherComponent,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                    disabledCount++
                }
                if (res.isFailure && disableFailure == null) {
                    disableFailure = res.exceptionOrNull()
                    Log.w(TAG, "Failed to disable alias ${otherComponent.className}", disableFailure)
                }
            }
        }

        // 3. Nudge/verify system launcher resolution without closing the running app.
        val launcherQueried = refreshLauncherQuery(appContext, pkg)
        val activeCount = countEnabledAliases(pm, resolvedMap)
        val selectedIsEnabled = isAliasEnabledInPackageManager(pm, selectedComponent, selected)

        if (context is Activity) {
            applyTaskDescription(context, selected)
        }

        val succeeded = selectedIsEnabled && activeCount == 1 && disableFailure == null
        return AliasSwitchResult(
            selected = selected,
            success = succeeded,
            enabledComponentClassName = selectedComponent.className,
            activeLauncherCount = activeCount,
            disabledCount = disabledCount,
            launcherCacheQueried = launcherQueried,
            errorMessage = if (!succeeded) {
                disableFailure?.localizedMessage ?: "Expected 1 active alias, found $activeCount"
            } else {
                null
            }
        )
    }

    /**
     * Checks the current active alias from PackageManager. Returns null only if none are active.
     */
    fun detectActiveManifestAlias(context: Context): LauncherAliasOption? {
        val appContext = context.applicationContext ?: context
        val pm = appContext.packageManager
        val explicitEnabled = LauncherAliasOption.entries.firstOrNull { alias ->
            val component = resolveComponentName(appContext, alias)
            runCatching {
                pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }.getOrDefault(false)
        }
        if (explicitEnabled != null) return explicitEnabled

        return LauncherAliasOption.entries.firstOrNull { alias ->
            val component = resolveComponentName(appContext, alias)
            isAliasEnabledInPackageManager(pm, component, alias)
        }
    }

    fun isAliasExclusivelyActive(context: Context, expected: LauncherAliasOption): Boolean {
        val appContext = context.applicationContext ?: context
        val pm = appContext.packageManager
        return LauncherAliasOption.entries.all { alias ->
            val component = resolveComponentName(appContext, alias)
            val enabled = isAliasEnabledInPackageManager(pm, component, alias)
            if (alias == expected) enabled else !enabled
        }
    }

    /**
     * Reconciles PackageManager with the persisted alias on app launch, boot, or app upgrade.
     * Avoids redundant PackageManager writes when the expected alias is already exclusively active.
     */
    fun ensurePersistedAliasApplied(
        context: Context,
        persisted: LauncherAliasOption
    ): AliasSwitchResult {
        val appContext = context.applicationContext ?: context
        if (isAliasExclusivelyActive(appContext, persisted)) {
            val comp = resolveComponentName(appContext, persisted)
            return AliasSwitchResult(
                selected = persisted,
                success = true,
                enabledComponentClassName = comp.className,
                activeLauncherCount = 1,
                disabledCount = LauncherAliasOption.entries.size - 1,
                launcherCacheQueried = false
            )
        }
        return switchLauncherAlias(appContext, persisted)
    }

    @Suppress("DEPRECATION")
    fun applyTaskDescription(activity: Activity, alias: LauncherAliasOption) {
        runCatching {
            val taskDescription = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityManager.TaskDescription.Builder()
                    .setLabel(alias.label)
                    .setIcon(alias.mipmapResId)
                    .build()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ActivityManager.TaskDescription(alias.label, alias.mipmapResId)
            } else {
                val bmp = BitmapFactory.decodeResource(activity.resources, alias.previewResId)
                ActivityManager.TaskDescription(alias.label, bmp)
            }
            activity.setTaskDescription(taskDescription)
        }
    }

    fun isAliasEnabledInPackageManager(
        pm: PackageManager,
        component: ComponentName,
        alias: LauncherAliasOption
    ): Boolean {
        return runCatching {
            when (pm.getComponentEnabledSetting(component)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                else -> alias == LauncherAliasOption.CALCULATOR
            }
        }.getOrDefault(alias == LauncherAliasOption.CALCULATOR)
    }

    private fun countEnabledAliases(
        pm: PackageManager,
        resolvedMap: Map<LauncherAliasOption, ComponentName>
    ): Int {
        return resolvedMap.count { (alias, comp) ->
            isAliasEnabledInPackageManager(pm, comp, alias)
        }
    }

    @Suppress("DEPRECATION")
    private fun hasActivityComponent(pm: PackageManager, component: ComponentName): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getActivityInfo(
                    component,
                    PackageManager.ComponentInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
                )
            } else {
                pm.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
            }
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun refreshLauncherQuery(context: Context, pkg: String): Boolean {
        var queried = false
        runCatching {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            if (launcherApps != null) {
                launcherApps.getActivityList(pkg, Process.myUserHandle())
                queried = true
            }
        }
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(pkg)
            }
            val pm = context.packageManager
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            if (resolved.isNotEmpty()) {
                queried = true
            }
        }
        return queried
    }
}
