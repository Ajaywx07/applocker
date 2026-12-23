package com.example.core.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Ensures the user's persisted launcher alias remains exclusively enabled after
 * device reboot or APK update across OEM ROMs.
 */
class AliasSyncBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = SecurityPreferences(context)
            AliasManager.ensurePersistedAliasApplied(context, prefs.state.value.activeAlias)
        }
    }
}
