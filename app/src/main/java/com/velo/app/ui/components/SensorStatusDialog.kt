@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velo.app.data.PairedBleDevice
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.sensors.normalizeBluetoothAddress
import com.velo.app.ui.settings.AddSensorButton
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ConnectedSensorEntry(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String
)

private fun buildConnectedSensorEntries(
    telemetry: RideTelemetry,
    pairedDevices: List<PairedBleDevice>,
    connectedDeviceAddresses: Set<String>,
    isWearOsConnected: Boolean
): List<ConnectedSensorEntry> {
    val entries = mutableListOf<ConnectedSensorEntry>()
    val normalizedConnected = connectedDeviceAddresses.map { normalizeBluetoothAddress(it) }.toSet()

    if (telemetry.isGpsActive) {
        entries += ConnectedSensorEntry(
            key = "gps",
            icon = Icons.Default.LocationOn,
            title = "GPS Location",
            subtitle = "Connected · 3D Satellite Fix"
        )
    }

    val connectedPairedDevices = pairedDevices.filter {
        normalizeBluetoothAddress(it.address) in normalizedConnected
    }

    var hasConnectedPairedHrm = false
    var hasConnectedPairedCsc = false
    var hasConnectedPairedPower = false

    connectedPairedDevices.forEach { device ->
        val types = device.enabledDataTypes.ifEmpty { device.detectedCapabilities }
        val isPower = SensorDataType.POWER in types
        val isHr = SensorDataType.HEART_RATE in types
        val isSpeed = SensorDataType.SPEED in types
        val isCadence = SensorDataType.CADENCE in types
        if (isHr) hasConnectedPairedHrm = true
        if (isSpeed || isCadence) hasConnectedPairedCsc = true
        if (isPower) hasConnectedPairedPower = true

        val icon = when {
            isPower -> Icons.Default.Bolt
            isHr -> Icons.Default.Favorite
            isSpeed || isCadence -> Icons.AutoMirrored.Filled.DirectionsBike
            else -> Icons.Default.Sensors
        }
        val details = buildList {
            if (isPower && telemetry.isBlePowerConnected) add("${telemetry.powerWatts} W")
            if (isHr && telemetry.isHeartRateConnected && telemetry.heartRateBpm > 0) {
                add("${telemetry.heartRateBpm} BPM")
            }
            if (isCadence && telemetry.isBleCadenceConnected) add("${telemetry.cadenceRpm} RPM")
            if (isSpeed && telemetry.isBleSpeedConnected) add("Speed Sensor")
        }
        val subtitle = if (details.isNotEmpty()) {
            "Connected · ${details.joinToString(" · ")}"
        } else {
            "Connected · Ready"
        }
        entries += ConnectedSensorEntry(
            key = "ble_${normalizeBluetoothAddress(device.address)}",
            icon = icon,
            title = device.name,
            subtitle = subtitle
        )
    }

    if (telemetry.isHeartRateConnected && !isWearOsConnected && !hasConnectedPairedHrm) {
        val subtitle = if (telemetry.heartRateBpm > 0) {
            "Connected · ${telemetry.heartRateBpm} BPM"
        } else {
            "Connected · Ready"
        }
        entries += ConnectedSensorEntry(
            key = "fallback_hr",
            icon = Icons.Default.Favorite,
            title = "Heart Rate",
            subtitle = subtitle
        )
    }

    if ((telemetry.isBleCadenceConnected || telemetry.isBleSpeedConnected) && !hasConnectedPairedCsc) {
        val subtitle = when {
            telemetry.isBleCadenceConnected && telemetry.isBleSpeedConnected ->
                "Connected · ${telemetry.cadenceRpm} RPM · Speed Sensor"
            telemetry.isBleCadenceConnected ->
                "Connected · ${telemetry.cadenceRpm} RPM"
            else ->
                "Connected · Wheel Speed"
        }
        entries += ConnectedSensorEntry(
            key = "fallback_csc",
            icon = Icons.AutoMirrored.Filled.DirectionsBike,
            title = "Speed & Cadence",
            subtitle = subtitle
        )
    }

    if (telemetry.isBlePowerConnected && !hasConnectedPairedPower) {
        entries += ConnectedSensorEntry(
            key = "fallback_power",
            icon = Icons.Default.Bolt,
            title = "Power Meter",
            subtitle = "Connected · ${telemetry.powerWatts} W"
        )
    }

    if (isWearOsConnected) {
        entries += ConnectedSensorEntry(
            key = "wear_os",
            icon = Icons.Default.Watch,
            title = "Wear OS Watch",
            subtitle = "Connected · Optical HR streaming"
        )
    }

    return entries
}

/**
 * Dynamic-Island-inspired sensor status overlay that springs out directly from the
 * top-right Sensors pill with staggered row entrances and zero border strokes.
 * Displays only currently connected sensors, or an empty state with the shared Add Sensor button.
 */
@Composable
fun SensorStatusDialog(
    telemetry: RideTelemetry,
    pairedDevices: List<PairedBleDevice> = emptyList(),
    connectedDeviceAddresses: Set<String> = emptySet(),
    isWearOsConnected: Boolean = false,
    onAddSensorsClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var isContentVisible by remember { mutableStateOf(false) }

    val connectedEntries = remember(telemetry, pairedDevices, connectedDeviceAddresses, isWearOsConnected) {
        buildConnectedSensorEntries(
            telemetry = telemetry,
            pairedDevices = pairedDevices,
            connectedDeviceAddresses = connectedDeviceAddresses,
            isWearOsConnected = isWearOsConnected
        )
    }

    LaunchedEffect(Unit) {
        isContentVisible = true
    }

    fun dismissWithAnimation() {
        view.performAppClickHaptic()
        scope.launch {
            isContentVisible = false
            delay(140)
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { dismissWithAnimation() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissWithAnimation() }
                )
                .statusBarsPadding()
                .padding(top = 12.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = isContentVisible,
                enter = fadeIn(tween(150)) + scaleIn(
                    initialScale = 0.35f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 380f
                    )
                ),
                exit = fadeOut(tween(120)) + scaleOut(
                    targetScale = 0.35f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(120)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(22.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sensors & Telemetry",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 20.sp,
                                fontFamily = getRobotoFlexFont(width = 90f, weight = 700)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (connectedEntries.isNotEmpty()) {
                                    "Connected sensor status"
                                } else {
                                    "Pair a Bluetooth sensor to get started"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                fontFamily = getRobotoFlexFont(width = 88f, weight = 400)
                            )
                        }

                        IconButton(
                            onClick = { dismissWithAnimation() },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    if (connectedEntries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No sensors connected",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                fontFamily = getRobotoFlexFont(width = 88f, weight = 400)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                count = connectedEntries.size,
                                key = { index -> connectedEntries[index].key }
                            ) { index ->
                                val entry = connectedEntries[index]
                                StaggeredMotionItem(index = index) {
                                    SensorListItemCard(
                                        icon = entry.icon,
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        isActive = true,
                                        activeStatusText = "Active",
                                        inactiveStatusText = "Off"
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    AddSensorButton(
                        onClick = {
                            scope.launch {
                                isContentVisible = false
                                delay(140)
                                onDismiss()
                                onAddSensorsClick()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StaggeredMotionItem(
    index: Int,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 35L)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = 380f
            )
        )
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * 18f
        }
    ) {
        content()
    }
}

@Composable
private fun SensorListItemCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    activeStatusText: String,
    inactiveStatusText: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 600),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontFamily = getRobotoFlexFont(width = 88f, weight = 400),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isActive) activeStatusText else inactiveStatusText,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 14.sp,
                    fontFamily = getRobotoFlexFont(width = 88f, weight = 600)
                )
            }
        }
    }
}
