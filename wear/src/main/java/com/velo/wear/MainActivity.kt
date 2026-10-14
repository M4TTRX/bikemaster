package com.velo.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.velo.wear.communication.WearCopilotManager
import com.velo.wear.communication.WearOsDataListenerService
import com.velo.wear.theme.VeloWearTheme
import com.velo.wear.ui.CopilotScreen

class MainActivity : ComponentActivity() {

    companion object {
        @Volatile
        var isForeground: Boolean = false
            internal set
    }

    private lateinit var copilotManager: WearCopilotManager

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        copilotManager.registerHeartRateSensor()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Cancel any pending launch notifications
        WearOsDataListenerService.cancelNotification(this)

        copilotManager = WearCopilotManager(this)

        checkAndRequestPermissions()

        setContent {
            val status by copilotManager.status.collectAsStateWithLifecycle()
            VeloWearTheme {
                CopilotScreen(status = status)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        WearOsDataListenerService.cancelNotification(this)
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf(Manifest.permission.BODY_SENSORS)
        if (Build.VERSION.SDK_INT >= 34) {
            permissions.add("android.permission.health.READ_HEART_RATE")
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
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
        checkAndRequestPermissions()
        copilotManager.registerHeartRateSensor()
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
