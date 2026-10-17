@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velo.app.data.PairedBleDevice
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Animated full sensor list modal dialog inspired by Stock Android's Privacy & Sensor indicators.
 * Adheres strictly to the Velo OLED zero-border design language: pure black/tonal surfaces,
 * high-contrast typography, and zero border strokes.
 */
@Composable
fun SensorStatusDialog(
    telemetry: RideTelemetry,
    pairedDevices: List<PairedBleDevice> = emptyList(),
    isWearOsConnected: Boolean = false,
    onAddSensorsClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var isContentVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isContentVisible = true
    }

    fun dismissWithAnimation() {
        view.performAppClickHaptic()
        scope.launch {
            isContentVisible = false
            delay(150)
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
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = isContentVisible,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(tween(130)) + scaleOut(
                    targetScale = 0.92f,
                    animationSpec = tween(130)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xFF141416))
                        .padding(22.dp)
                ) {
                    // Header Section
                    Text(
                        text = "Sensors & Telemetry",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 700)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Connected sensor status",
                        color = Color(0xFFA3A3A3),
                        fontSize = 13.sp,
                        fontFamily = getRobotoFlexFont(width = 85f, weight = 400)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Sensor Items List
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 1. GPS Sensor Card
                        item {
                            SensorListItemCard(
                                icon = Icons.Default.LocationOn,
                                title = "GPS Location",
                                subtitle = if (telemetry.isGpsActive) {
                                    "Connected · 3D Satellite Fix"
                                } else {
                                    "Searching for satellites..."
                                },
                                isActive = telemetry.isGpsActive,
                                activeStatusText = "Active",
                                inactiveStatusText = "Standby"
                            )
                        }

                        // 2. Heart Rate Sensor Card
                        item {
                            val hrmName = pairedDevices.firstOrNull {
                                it.detectedCapabilities.contains(SensorDataType.HEART_RATE) ||
                                    it.enabledDataTypes.contains(SensorDataType.HEART_RATE)
                            }?.name
                            val title = hrmName ?: "Heart Rate"
                            val subtitle = if (telemetry.isHeartRateConnected) {
                                if (telemetry.heartRateBpm > 0) {
                                    "Connected · ${telemetry.heartRateBpm} BPM"
                                } else {
                                    "Connected · Ready"
                                }
                            } else {
                                "Disconnected"
                            }
                            SensorListItemCard(
                                icon = Icons.Default.Favorite,
                                title = title,
                                subtitle = subtitle,
                                isActive = telemetry.isHeartRateConnected,
                                activeStatusText = "Active",
                                inactiveStatusText = "Off"
                            )
                        }

                        // 3. Speed & Cadence Sensor Card
                        item {
                            val cscName = pairedDevices.firstOrNull {
                                it.detectedCapabilities.contains(SensorDataType.CADENCE) ||
                                    it.detectedCapabilities.contains(SensorDataType.SPEED) ||
                                    it.enabledDataTypes.contains(SensorDataType.CADENCE) ||
                                    it.enabledDataTypes.contains(SensorDataType.SPEED)
                            }?.name
                            val title = cscName ?: "Speed & Cadence"
                            val isCscActive = telemetry.isBleCadenceConnected || telemetry.isBleSpeedConnected
                            val subtitle = when {
                                telemetry.isBleCadenceConnected && telemetry.isBleSpeedConnected ->
                                    "Connected · ${telemetry.cadenceRpm} RPM · Speed Sensor"
                                telemetry.isBleCadenceConnected ->
                                    "Connected · ${telemetry.cadenceRpm} RPM"
                                telemetry.isBleSpeedConnected ->
                                    "Connected · Wheel Speed"
                                else ->
                                    "Disconnected"
                            }
                            SensorListItemCard(
                                icon = Icons.AutoMirrored.Filled.DirectionsBike,
                                title = title,
                                subtitle = subtitle,
                                isActive = isCscActive,
                                activeStatusText = "Active",
                                inactiveStatusText = "Off"
                            )
                        }

                        // 4. Power Meter Sensor Card
                        item {
                            val powerName = pairedDevices.firstOrNull {
                                it.detectedCapabilities.contains(SensorDataType.POWER) ||
                                    it.enabledDataTypes.contains(SensorDataType.POWER)
                            }?.name
                            val title = powerName ?: "Power Meter"
                            val subtitle = if (telemetry.isBlePowerConnected) {
                                "Connected · ${telemetry.powerWatts} W"
                            } else {
                                "Disconnected"
                            }
                            SensorListItemCard(
                                icon = Icons.Default.Bolt,
                                title = title,
                                subtitle = subtitle,
                                isActive = telemetry.isBlePowerConnected,
                                activeStatusText = "Active",
                                inactiveStatusText = "Off"
                            )
                        }

                        // 5. Wear OS Companion Card (if connected or optical HR streaming)
                        if (isWearOsConnected) {
                            item {
                                SensorListItemCard(
                                    icon = Icons.Default.Watch,
                                    title = "Wear OS Watch",
                                    subtitle = "Connected · Optical HR streaming",
                                    isActive = true,
                                    activeStatusText = "Active",
                                    inactiveStatusText = "Off"
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Bottom Action Row (Stock Android style: [Add sensors]  [Done])
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // "Add sensors" Action Button
                        val addInteractionSource = remember { MutableInteractionSource() }
                        val isAddPressed by addInteractionSource.collectIsPressedAsState()
                        val addScale by animateFloatAsState(
                            targetValue = if (isAddPressed) 0.95f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "addSensorsScale"
                        )

                        Box(
                            modifier = Modifier
                                .scale(addScale)
                                .clip(CircleShape)
                                .background(Color(0xFF272A30))
                                .clickable(
                                    interactionSource = addInteractionSource,
                                    indication = null
                                ) {
                                    view.performAppClickHaptic()
                                    scope.launch {
                                        isContentVisible = false
                                        delay(150)
                                        onDismiss()
                                        onAddSensorsClick()
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add sensors",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Add sensors",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontFamily = getRobotoFlexFont(width = 90f, weight = 600)
                                )
                            }
                        }

                        // "Done" Action Button
                        val doneInteractionSource = remember { MutableInteractionSource() }
                        val isDonePressed by doneInteractionSource.collectIsPressedAsState()
                        val doneScale by animateFloatAsState(
                            targetValue = if (isDonePressed) 0.95f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "doneButtonScale"
                        )

                        Box(
                            modifier = Modifier
                                .scale(doneScale)
                                .clip(CircleShape)
                                .background(Color(0xFFE2E2E6))
                                .clickable(
                                    interactionSource = doneInteractionSource,
                                    indication = null
                                ) {
                                    dismissWithAnimation()
                                }
                                .padding(horizontal = 24.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Done",
                                color = Color(0xFF141416),
                                fontSize = 14.sp,
                                fontFamily = getRobotoFlexFont(width = 90f, weight = 700)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Individual sensor row card styled as a clean zero-border rounded card with neutral icon badge.
 */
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
            .background(Color(0xFF202328))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Circular Badge with Neutral-Colored Icon
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C3037)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color(0xFFE2E2E6),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Title & Subtitle column
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 600),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = if (isActive) Color(0xFFC4C7C5) else Color(0xFF75787E),
                    fontSize = 12.sp,
                    fontFamily = getRobotoFlexFont(width = 85f, weight = 400),
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Status Pill (Active / Standby / Off)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isActive) MaterialTheme.colorScheme.primaryContainer else Color(0xFF2B2E34)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isActive) activeStatusText else inactiveStatusText,
                    color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFF8E9196),
                    fontSize = 11.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 600)
                )
            }
        }
    }
}
