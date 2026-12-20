package com.example.core.security

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager

/**
 * Centralizes FLAG_SECURE enforcement and instant memory hygiene for sensitive screens.
 */
object SecureActivityGuard {

    fun enableFlagSecure(activity: Activity) {
        activity.window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
    }

    fun disableFlagSecure(activity: Activity) {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /**
     * Recycles and clears an in-memory map of decrypted Bitmaps immediately on backgrounding.
     */
    fun wipeBitmapCache(cache: MutableMap<String, Bitmap>) {
        val values = cache.values.toList()
        cache.clear()
        values.forEach { bitmap ->
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun wipeByteBuffers(buffers: MutableList<ByteArray>) {
        buffers.forEach { it.fill(0) }
        buffers.clear()
    }
}
