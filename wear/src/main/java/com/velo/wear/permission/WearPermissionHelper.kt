package com.velo.wear.permission

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class WearPermissionState {
    GRANTED,
    RATIONALE,
    PERMANENTLY_DENIED
}

object WearPermissionHelper {

    private const val TAG = "WearPermissionHelper"
    private const val API_HEALTH_PERMISSIONS = 34

    fun getRequiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        val permissions = mutableListOf(Manifest.permission.BODY_SENSORS)
        if (sdkInt >= API_HEALTH_PERMISSIONS) {
            permissions.add("android.permission.health.READ_HEART_RATE")
        }
        return permissions.toTypedArray()
    }

    fun getMissingPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): List<String> {
        return getRequiredPermissions(sdkInt).filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasAllPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        return getMissingPermissions(context, sdkInt).isEmpty()
    }

    fun shouldShowRationale(
        activity: Activity,
        missingPermissions: List<String>
    ): Boolean {
        return missingPermissions.any { permission ->
            ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
    }

    fun computePermissionState(
        hasAllPermissions: Boolean,
        shouldShowRationale: Boolean,
        hasRequestedBefore: Boolean
    ): WearPermissionState {
        return when {
            hasAllPermissions -> WearPermissionState.GRANTED
            shouldShowRationale -> WearPermissionState.RATIONALE
            hasRequestedBefore -> WearPermissionState.PERMANENTLY_DENIED
            else -> WearPermissionState.RATIONALE
        }
    }

    fun shouldPromptOnLaunch(
        hasAllPermissions: Boolean,
        hasRequestedThisLaunch: Boolean,
        hasRequestedBefore: Boolean,
        shouldShowRationale: Boolean
    ): Boolean {
        return !hasAllPermissions && !hasRequestedThisLaunch && !hasRequestedBefore && !shouldShowRationale
    }

    fun openAppSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Application details settings not found", e)
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (innerNotFound: ActivityNotFoundException) {
                Log.e(TAG, "System settings not found", innerNotFound)
            } catch (innerSecurity: SecurityException) {
                Log.e(TAG, "Security exception opening system settings", innerSecurity)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception opening app details settings", e)
        }
    }
}
