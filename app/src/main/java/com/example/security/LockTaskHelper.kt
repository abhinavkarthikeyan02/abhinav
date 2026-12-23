package com.example.security

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.view.Window
import android.view.WindowManager

object LockTaskHelper {

    /**
     * Blocks screenshots, screen recording, and non-secure display capture on the window.
     */
    fun applyFlagSecure(window: Window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /**
     * Returns true only when Android confirms the app is pinned or locked in LockTask mode.
     */
    fun isAppPinned(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Triggers Android screen pinning (user confirmation dialog unless Device Owner).
     */
    fun safeStartLockTask(activity: Activity): Boolean {
        return try {
            if (!isAppPinned(activity)) {
                activity.startLockTask()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Releases screen pinning when the exam is submitted or ended.
     */
    fun safeStopLockTask(activity: Activity) {
        try {
            if (isAppPinned(activity)) {
                activity.stopLockTask()
            }
        } catch (_: Exception) {
        }
    }
}
