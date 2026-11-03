@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.velo.app.health.HealthConnectAvailability
import com.velo.app.health.HealthConnectManager
import com.velo.app.model.HealthConnectConfig
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic

private const val TAG = "HealthConnectSection"

private data class ExportDataTypeChipItem(
    val label: String,
    val isEnabled: Boolean,
    val onToggle: (HealthConnectConfig) -> HealthConnectConfig
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthConnectSection(
    config: HealthConnectConfig,
    availability: HealthConnectAvailability,
    isAuthorized: Boolean,
    onUpdateConfig: ((HealthConnectConfig) -> HealthConnectConfig) -> Unit,
    onRefreshStatus: () -> Unit = {},
    onToggleSyncEnabled: (Boolean) -> Unit = { enabled ->
        onUpdateConfig { current ->
            current.copy(
                isSyncEnabled = enabled,
                hasDismissedInvite = if (enabled) false else current.hasDismissedInvite
            )
        }
    },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current

    val permissionsToRequest = remember(config) {
        HealthConnectManager.permissionsForConfig(config)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { grantedPermissions ->
        if (grantedPermissions.isNotEmpty()) {
            onToggleSyncEnabled(true)
        }
        onRefreshStatus()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshStatus()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Health & Export",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            fontFamily = getRobotoFlexFont(width = 100f, weight = 700),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            // 1. Connection Status Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = if (isAuthorized) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                val statusSubtitle = when (availability) {
                    HealthConnectAvailability.AVAILABLE -> {
                        if (isAuthorized) {
                            "Connected • Permissions granted"
                        } else {
                            "Permissions required"
                        }
                    }
                    HealthConnectAvailability.UPDATE_REQUIRED -> "Health Connect update required"
                    HealthConnectAvailability.NOT_SUPPORTED -> "Not available on this device"
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Health Connect",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 600)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusSubtitle,
                        color = if (availability == HealthConnectAvailability.AVAILABLE && isAuthorized) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 400)
                    )
                }

                if (availability == HealthConnectAvailability.AVAILABLE) {
                    if (isAuthorized) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Connected",
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontSize = 12.sp,
                                fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable {
                                    view.performAppClickHaptic()
                                    val perms = if (permissionsToRequest.isNotEmpty()) {
                                        permissionsToRequest
                                    } else {
                                        HealthConnectManager.permissionsForConfig(
                                            config.copy(isSyncEnabled = true)
                                        )
                                    }
                                    try {
                                        permissionLauncher.launch(perms)
                                    } catch (e: ActivityNotFoundException) {
                                        Log.w(TAG, "Health Connect permission controller activity not found", e)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Connect",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 12.sp,
                                fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // 2. Master Sync Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Rides to Health Connect",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 600)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Automatically upload workouts when saving a trip",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 400)
                    )
                }

                Switch(
                    checked = config.isSyncEnabled,
                    onCheckedChange = { enabled ->
                        view.performAppClickHaptic()
                        onToggleSyncEnabled(enabled)
                    }
                )
            }

            // 3. Exported Data Types Filter Chips (visible when isSyncEnabled is true)
            AnimatedVisibility(visible = config.isSyncEnabled) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                    ) {
                        Text(
                            text = "Exported Data Types:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontFamily = getRobotoFlexFont(width = 90f, weight = 500)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val chipItems = listOf(
                            ExportDataTypeChipItem(
                                label = "GPS Route",
                                isEnabled = config.syncExerciseRoute,
                                onToggle = { it.copy(syncExerciseRoute = !it.syncExerciseRoute) }
                            ),
                            ExportDataTypeChipItem(
                                label = "Speed & Distance",
                                isEnabled = config.syncSpeedAndDistance,
                                onToggle = { it.copy(syncSpeedAndDistance = !it.syncSpeedAndDistance) }
                            ),
                            ExportDataTypeChipItem(
                                label = "Heart Rate",
                                isEnabled = config.syncHeartRate,
                                onToggle = { it.copy(syncHeartRate = !it.syncHeartRate) }
                            ),
                            ExportDataTypeChipItem(
                                label = "Power",
                                isEnabled = config.syncPower,
                                onToggle = { it.copy(syncPower = !it.syncPower) }
                            ),
                            ExportDataTypeChipItem(
                                label = "Cadence",
                                isEnabled = config.syncCadence,
                                onToggle = { it.copy(syncCadence = !it.syncCadence) }
                            )
                        )

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            chipItems.forEach { chip ->
                                val interactionSource = remember { MutableInteractionSource() }
                                val isPressed by interactionSource.collectIsPressedAsState()
                                val chipScale by animateFloatAsState(
                                    targetValue = if (isPressed) 0.93f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    label = "HealthConnectTypeChipScale"
                                )

                                val chipBg = if (chip.isEnabled) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                                val chipText = if (chip.isEnabled) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }

                                Box(
                                    modifier = Modifier
                                        .scale(chipScale)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(chipBg)
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = null
                                        ) {
                                            view.performAppClickHaptic()
                                            onUpdateConfig(chip.onToggle)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = chip.label,
                                        color = chipText,
                                        fontSize = 13.sp,
                                        fontFamily = getRobotoFlexFont(
                                            width = 90f,
                                            weight = if (chip.isEnabled) 700 else 400
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // 4. Manage System Permissions Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        view.performAppClickHaptic()
                        try {
                            val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                            context.startActivity(intent)
                        } catch (e: ActivityNotFoundException) {
                            Log.w(TAG, "Health Connect system settings activity not found", e)
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Manage System Permissions",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 600)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Open Android Health Connect access settings",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 400)
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open Health Connect Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
