package com.voicepilot

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.os.Build

class FastCommandRouter(
    private val context: Context,
    private val accessibilityService: PilotAccessibilityService?
) {

    /**
     * Checks the voice command for instant offline actions.
     * Returns true if the command was handled locally.
     */
    fun route(command: String): Boolean {
        val cmd = command.trim().lowercase()
        return when {
            (cmd.startsWith("open ") && !rawCommand.lowercase().contains(" and ") && !rawCommand.lowercase().contains(" search ")) -> openApp(cmd.substringAfter("open ").trim())
            cmd == "flashlight on" || cmd == "flashlight off" -> setFlashlight(cmd == "flashlight on")
            cmd == "go home" -> goHome()
            cmd == "go back" -> goBack()
            else -> false
        }
    }

    private fun openApp(query: String): Boolean {
        val pm = context.packageManager
        val matchName = query.lowercase()

        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(intent, 0)

        for (info in activities) {
            val label = info.loadLabel(pm)?.toString()?.lowercase() ?: ""
            val className = info.activityInfo?.name?.lowercase() ?: ""
            val packageName = info.activityInfo?.packageName ?: ""

            if (label.contains(matchName) || className.contains(matchName) || packageName.contains(matchName)) {
                val launchIntent = pm.getLaunchIntentForPackage(packageName)
                if (launchIntent != null) {
                    context.startActivity(launchIntent)
                    return true
                }
            }
        }
        return false
    }

    private fun setFlashlight(enabled: Boolean): Boolean {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull() ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                cameraManager.setTorchMode(cameraId, enabled)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun goHome(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false
        }
        return accessibilityService
            ?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            ?: false
    }

    private fun goBack(): Boolean {
        accessibilityService?.pressBack()
        return true
    }
}