package com.velo.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.velo.wear.communication.WearCopilotManager
import com.velo.wear.communication.WearOsDataListenerService
import com.velo.wear.permission.WearPermissionHelper
import com.velo.wear.permission.WearPermissionState
import com.velo.wear.theme.VeloWearTheme
import com.velo.wear.ui.CopilotScreen
import com.velo.wear.ui.WearPermissionScreen

class MainActivity : ComponentActivity() {

    companion object {
        private const val PREFS_NAME = "velo_wear_prefs"
        private const val KEY_PERMISSION_REQUESTED = "permission_requested"
        private const val KEY_HAS_REQUESTED_THIS_LAUNCH = "has_requested_this_launch"

        @Volatile
        var isForeground: Boolean = false
            internal set
    }

    private lateinit var copilotManager: WearCopilotManager
    private var hasRequestedThisLaunch: Boolean = false

    internal var permissionState by mutableStateOf(WearPermissionState.GRANTED)
        private set

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updatePermissionState(promptIfFirstLaunch = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        hasRequestedThisLaunch = savedInstanceState?.getBoolean(KEY_HAS_REQUESTED_THIS_LAUNCH, false) ?: false

        // Cancel any pending launch notifications
        WearOsDataListenerService.cancelNotification(this)

        copilotManager = WearCopilotManager(this)

        updatePermissionState(promptIfFirstLaunch = true)

        setContent {
            val status by copilotManager.status.collectAsStateWithLifecycle()
            val telemetry by copilotManager.telemetry.collectAsStateWithLifecycle()
            val localHeartRateBpm by copilotManager.localHeartRateBpm.collectAsStateWithLifecycle()
            val shouldKeepScreenOn = permissionState == WearPermissionState.GRANTED
            DisposableEffect(shouldKeepScreenOn) {
                if (shouldKeepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            VeloWearTheme {
                if (permissionState == WearPermissionState.GRANTED) {
                    CopilotScreen(
                        status = status,
                        telemetry = telemetry,
                        localHeartRateBpm = localHeartRateBpm
                    )
                } else {
                    WearPermissionScreen(
                        isPermanentlyDenied = permissionState == WearPermissionState.PERMANENTLY_DENIED,
                        onGrantClick = { requestPermissions() },
                        onOpenSettingsClick = { WearPermissionHelper.openAppSettings(this@MainActivity) }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HAS_REQUESTED_THIS_LAUNCH, hasRequestedThisLaunch)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        WearOsDataListenerService.cancelNotification(this)
    }

    private fun updatePermissionState(promptIfFirstLaunch: Boolean = false) {
        val missing = WearPermissionHelper.getMissingPermissions(this)
        if (missing.isEmpty()) {
            permissionState = WearPermissionState.GRANTED
            copilotManager.registerHeartRateSensor()
            return
        }

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasRequestedBefore = prefs.getBoolean(KEY_PERMISSION_REQUESTED, false)
        val shouldShowRationale = WearPermissionHelper.shouldShowRationale(this, missing)

        if (promptIfFirstLaunch && WearPermissionHelper.shouldPromptOnLaunch(
                hasAllPermissions = false,
                hasRequestedThisLaunch = hasRequestedThisLaunch,
                hasRequestedBefore = hasRequestedBefore,
                shouldShowRationale = shouldShowRationale
            )
        ) {
            hasRequestedThisLaunch = true
            prefs.edit().putBoolean(KEY_PERMISSION_REQUESTED, true).apply()
            permissionLauncher.launch(missing.toTypedArray())
        }

        permissionState = WearPermissionHelper.computePermissionState(
            hasAllPermissions = false,
            shouldShowRationale = shouldShowRationale,
            hasRequestedBefore = hasRequestedBefore
        )
    }

    internal fun requestPermissions() {
        val missing = WearPermissionHelper.getMissingPermissions(this)
        if (missing.isNotEmpty()) {
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PERMISSION_REQUESTED, true)
                .apply()
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            updatePermissionState(promptIfFirstLaunch = false)
        }
    }

    override fun onStart() {
        super.onStart()
        isForeground = true
        copilotManager.start()
    }

    override fun onResume() {
        super.onResume()
        WearOsDataListenerService.cancelNotification(this)
        updatePermissionState(promptIfFirstLaunch = false)
    }

    override fun onStop() {
        super.onStop()
        isForeground = false
        copilotManager.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        isForeground = false
        if (::copilotManager.isInitialized) {
            copilotManager.destroy()
        }
    }
}
