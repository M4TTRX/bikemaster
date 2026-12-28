@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.summary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Terrain
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.model.metersToDisplayDistance
import com.velo.app.model.metersToDisplayElevation
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.UnitSystem
import com.velo.app.ui.theme.HrZone1Warmup
import com.velo.app.ui.theme.HrZone1WarmupLight
import com.velo.app.ui.theme.HrZone2Aerobic
import com.velo.app.ui.theme.HrZone2AerobicLight
import com.velo.app.ui.theme.HrZone3Cardio
import com.velo.app.ui.theme.HrZone3CardioLight
import com.velo.app.ui.theme.HrZone4Peak
import com.velo.app.ui.theme.HrZone4PeakLight
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.viewmodel.SaveRideState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RideSummaryScreen(
    ride: CompletedRide?,
    unitSystem: UnitSystem,
    saveRideState: SaveRideState,
    onSaveTripClick: () -> Unit,
    onDiscardTripClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val scrollState = rememberScrollState()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surfaceCard = MaterialTheme.colorScheme.surfaceContainer
    val textPrimary = MaterialTheme.colorScheme.onBackground
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val hrZone1Color = if (isDark) HrZone1Warmup else HrZone1WarmupLight
    val hrZone2Color = if (isDark) HrZone2Aerobic else HrZone2AerobicLight
    val hrZone3Color = if (isDark) HrZone3Cardio else HrZone3CardioLight
    val hrZone4Color = if (isDark) HrZone4Peak else HrZone4PeakLight

    val isMetric = unitSystem == UnitSystem.METRIC
    val distanceUnit = if (isMetric) "KM" else "MI"
    val speedUnit = if (isMetric) "KM/H" else "MPH"
    val elevationUnit = if (isMetric) "M" else "FT"

    val distanceValue = if (ride != null) {
        val dist = metersToDisplayDistance(ride.distanceMeters, unitSystem)
        String.format(Locale.US, "%.2f", dist)
    } else "0.00"

    val avgSpeedValue = if (ride != null) {
        val spd = kmhToDisplaySpeed(ride.avgSpeedKmh, unitSystem)
        String.format(Locale.US, "%.1f", spd)
    } else "0.0"

    val maxSpeedValue = if (ride != null) {
        val spd = kmhToDisplaySpeed(ride.maxSpeedKmh, unitSystem)
        String.format(Locale.US, "%.1f", spd)
    } else "0.0"

    val elevationGainValue = if (ride != null) {
        val elev = metersToDisplayElevation(ride.elevationGainMeters, unitSystem)
        String.format(Locale.US, "%.0f", elev)
    } else "0"

    val formattedDuration = if (ride != null) {
        val secs = ride.durationSeconds
        val hours = secs / 3600
        val minutes = (secs % 3600) / 60
        val remainingSecs = secs % 60
        if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, remainingSecs)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, remainingSecs)
        }
    } else "00:00"

    val formattedDate = remember(ride?.startTimeEpochMs) {
        ride?.startTimeEpochMs?.let {
            val sdf = SimpleDateFormat("EEEE, MMM d • h:mm a", Locale.getDefault())
            sdf.format(Date(it))
        } ?: "Completed Ride"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Scrollable content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(top = 16.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Badge & Title
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                    contentDescription = "Ride Complete",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Congrats!",
                color = textPrimary,
                fontSize = 28.sp,
                fontFamily = getRobotoFlexFont(width = 100f, weight = 800)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = formattedDate,
                color = textSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(20.dp))

            val isBannerVisible = saveRideState !is SaveRideState.Idle &&
                saveRideState !is SaveRideState.NeedsHealthConnectPermission
            AnimatedVisibility(
                visible = isBannerVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                when (saveRideState) {
                    is SaveRideState.Saving -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = surfaceCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Saving ride to Health Connect & GPX...",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    is SaveRideState.Success -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Saved",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = saveRideState.message,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    is SaveRideState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = saveRideState.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    else -> {}
                }
            }

            // PRIMARY HERO STATS (Distance, Duration, Avg Speed, Max Speed)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = surfaceCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    // Distance Hero
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "DISTANCE",
                                color = textSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = distanceValue,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 42.sp,
                                fontFamily = getRobotoFlexFont(width = 60f, weight = 700),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                        Text(
                            text = distanceUnit,
                            color = textSecondary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Duration, Avg Speed, Max Speed row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SummaryMetricItem(
                            label = "DURATION",
                            value = formattedDuration,
                            unit = "",
                            accentColor = MaterialTheme.colorScheme.onSurface,
                            icon = Icons.Default.Timer
                        )
                        SummaryMetricItem(
                            label = "AVG SPEED",
                            value = avgSpeedValue,
                            unit = speedUnit,
                            accentColor = MaterialTheme.colorScheme.onSurface
                        )
                        SummaryMetricItem(
                            label = "MAX SPEED",
                            value = maxSpeedValue,
                            unit = speedUnit,
                            accentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // SECONDARY STATS (Cadence, Power, Elevation)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = surfaceCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "PERFORMANCE & ELEVATION",
                        color = textSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Elevation
                        SummaryMetricItem(
                            label = "ELEV GAIN",
                            value = elevationGainValue,
                            unit = elevationUnit,
                            accentColor = MaterialTheme.colorScheme.onSurface,
                            icon = Icons.Default.Terrain
                        )

                        // Cadence (only when sensor data was recorded)
                        ride?.avgCadenceRpm?.let { cad ->
                            SummaryMetricItem(
                                label = "AVG CADENCE",
                                value = "$cad",
                                unit = "RPM",
                                accentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Power (only when sensor data was recorded)
                        ride?.avgPowerWatts?.let { watts ->
                            SummaryMetricItem(
                                label = "AVG POWER",
                                value = "$watts",
                                unit = "W",
                                accentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (ride?.maxPowerWatts != null && ride.maxPowerWatts > 0) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Peak Power",
                                color = textSecondary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "${ride.maxPowerWatts} W",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // HEART RATE & ZONE STATS SECTION
            val hasHrData = ride != null &&
                (ride.avgHeartRateBpm != null || ride.heartRateZoneDurationsSeconds.any { it.value > 0 })
            if (hasHrData) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = surfaceCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "HEART RATE ZONES",
                                color = textSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            if (ride.avgHeartRateBpm != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = hrZone4Color,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Avg ${ride.avgHeartRateBpm} bpm",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        maxLines = 1
                                    )
                                    if (ride.maxHeartRateBpm != null) {
                                        Text(
                                            text = " • Max ${ride.maxHeartRateBpm}",
                                            color = textSecondary,
                                            fontSize = 14.sp,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Heart Rate Zone Split Visual Bar
                        val totalZoneSeconds = ride.heartRateZoneDurationsSeconds.values.sum().coerceAtLeast(1L)
                        val warmupSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.WARMUP] ?: 0L
                        val aerobicSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.AEROBIC] ?: 0L
                        val cardioSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.CARDIO] ?: 0L
                        val peakSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.PEAK] ?: 0L

                        // Multi-colored distribution bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            if (warmupSecs > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(warmupSecs.toFloat() / totalZoneSeconds)
                                        .fillMaxSize()
                                        .background(hrZone1Color)
                                )
                            }
                            if (aerobicSecs > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(aerobicSecs.toFloat() / totalZoneSeconds)
                                        .fillMaxSize()
                                        .background(hrZone2Color)
                                )
                            }
                            if (cardioSecs > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(cardioSecs.toFloat() / totalZoneSeconds)
                                        .fillMaxSize()
                                        .background(hrZone3Color)
                                )
                            }
                            if (peakSecs > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(peakSecs.toFloat() / totalZoneSeconds)
                                        .fillMaxSize()
                                        .background(hrZone4Color)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Zone Breakdowns
                        ZoneDurationRow(
                            zoneName = "Zone 1: Warmup",
                            color = hrZone1Color,
                            seconds = warmupSecs,
                            totalSeconds = totalZoneSeconds
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ZoneDurationRow(
                            zoneName = "Zone 2: Aerobic",
                            color = hrZone2Color,
                            seconds = aerobicSecs,
                            totalSeconds = totalZoneSeconds
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ZoneDurationRow(
                            zoneName = "Zone 3: Cardio",
                            color = hrZone3Color,
                            seconds = cardioSecs,
                            totalSeconds = totalZoneSeconds
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ZoneDurationRow(
                            zoneName = "Zone 4: Peak",
                            color = hrZone4Color,
                            seconds = peakSecs,
                            totalSeconds = totalZoneSeconds
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // BOTTOM TWO BUTTONS: Left = "Discard Trip", Right = "Save Trip"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val discardContainerColor = MaterialTheme.colorScheme.errorContainer
            val discardContentColor = MaterialTheme.colorScheme.onErrorContainer

            // Left Button: Discard Trip
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .clip(CircleShape)
                    .background(discardContainerColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = discardContentColor),
                        onClick = {
                            view.performAppClickHaptic()
                            onDiscardTripClick()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Discard Trip",
                        tint = discardContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Discard Trip",
                        color = discardContentColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Right Button: Save Trip
            val isSaved = saveRideState is SaveRideState.Success
            val isSaving = saveRideState is SaveRideState.Saving

            val saveContainerColor = when {
                isSaved -> MaterialTheme.colorScheme.primaryContainer
                isSaving -> MaterialTheme.colorScheme.surfaceContainer
                else -> MaterialTheme.colorScheme.primary
            }

            val saveTextColor = when {
                isSaved -> MaterialTheme.colorScheme.onPrimaryContainer
                isSaving -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onPrimary
            }

            Box(
                modifier = Modifier
                    .weight(1.2f)
                    .height(58.dp)
                    .clip(CircleShape)
                    .background(saveContainerColor)
                    .clickable(
                        enabled = !isSaving,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = saveTextColor),
                        onClick = {
                            view.performAppClickHaptic()
                            onSaveTripClick()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Saving...",
                            color = saveTextColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (isSaved) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Saved",
                            tint = saveTextColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Saved",
                            color = saveTextColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = "Save Trip",
                            tint = saveTextColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Save Trip",
                            color = saveTextColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricItem(
    label: String,
    value: String,
    unit: String,
    accentColor: Color = MaterialTheme.colorScheme.onSurface,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 86f, weight = 700),
                letterSpacing = 0.3.sp
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = accentColor,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFeatureSettings = "tnum"
                )
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ZoneDurationRow(
    zoneName: String,
    color: Color,
    seconds: Long,
    totalSeconds: Long
) {
    val mins = seconds / 60
    val secs = seconds % 60
    val percent = ((seconds.toFloat() / totalSeconds.toFloat()) * 100f).toInt()
    val formattedTime = if (mins > 0) "${mins}m ${secs}s" else "${secs}s"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = zoneName,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp
            )
        }
        Text(
            text = "$formattedTime ($percent%)",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = "tnum"
            )
        )
    }
}
