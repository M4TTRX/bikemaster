@file:Suppress(
    "MagicNumber",
    "LongMethod",
    "FunctionNaming",
    "LongParameterList",
    "CyclomaticComplexMethod",
    "TooManyFunctions"
)

package com.velo.app.ui.rides

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.TimedSample
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.model.metersToDisplayDistance
import com.velo.app.model.metersToDisplayElevation
import com.velo.app.ui.map.VeloMapLibreCanvas
import com.velo.app.ui.theme.DarkErrorContainer
import com.velo.app.ui.theme.DarkOnErrorContainer
import com.velo.app.ui.theme.DarkPrimary
import com.velo.app.ui.theme.DarkSurfaceContainer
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
import com.velo.app.viewmodel.PastRideDetailState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TelemetryStreamChartConfig(
    val title: String,
    val samples: List<TimedSample<Float>>,
    val lineColor: Color,
    val unit: String,
    val decimals: Int,
    val showHrZonesLegend: Boolean = false
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PastRideDetailScreen(
    detailState: PastRideDetailState,
    unitSystem: UnitSystem,
    onBackClick: () -> Unit,
    onShareClick: (String) -> Unit,
    onDeleteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background

    when (detailState) {
        is PastRideDetailState.Closed -> Unit
        is PastRideDetailState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(bgColor),
                contentAlignment = Alignment.Center
            ) {
                ContainedLoadingIndicator()
            }
        }
        is PastRideDetailState.Error -> {
            val view = LocalView.current
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = detailState.message,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontFamily = getRobotoFlexFont(width = 92f, weight = 600)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    FilledTonalButton(
                        onClick = {
                            view.performAppClickHaptic()
                            onBackClick()
                        },
                        shapes = ButtonDefaults.shapes()
                    ) {
                        Text("Back to Rides")
                    }
                }
            }
        }
        is PastRideDetailState.Content -> {
            PastRideDetailContent(
                ride = detailState.ride,
                route = detailState.route,
                unitSystem = unitSystem,
                onBackClick = onBackClick,
                onShareClick = { onShareClick(detailState.ride.id) },
                onDeleteClick = { onDeleteClick(detailState.ride.id) },
                modifier = modifier
            )
        }
    }
}

@Composable
private fun PastRideDetailContent(
    ride: CompletedRide,
    route: GpxRoute?,
    unitSystem: UnitSystem,
    onBackClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isMapFullScreen by remember { mutableStateOf(false) }

    if (isMapFullScreen && route != null) {
        FullScreenMapDialog(
            route = route,
            title = ride.title,
            onDismiss = { isMapFullScreen = false }
        )
    }

    if (showDeleteConfirm) {
        DeleteRideConfirmationDialog(
            rideTitle = ride.title,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteClick()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .verticalScroll(scrollState)
    ) {
        RideDetailTopSection(
            route = route,
            isMapFullScreen = isMapFullScreen,
            onBackClick = onBackClick,
            onShareClick = onShareClick,
            onDeleteRequest = { showDeleteConfirm = true },
            onOpenFullScreenMap = { isMapFullScreen = true }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            RideTitleAndShareSection(
                title = ride.title,
                startTimeEpochMs = ride.startTimeEpochMs,
                endTimeEpochMs = ride.endTimeEpochMs,
                onShareClick = onShareClick
            )

            Spacer(modifier = Modifier.height(16.dp))

            RideHeroStatsBento(
                ride = ride,
                route = route,
                unitSystem = unitSystem
            )

            Spacer(modifier = Modifier.height(16.dp))

            TelemetryChartsCard(
                ride = ride,
                route = route,
                unitSystem = unitSystem
            )

            val hasHrZones = ride.avgHeartRateBpm != null ||
                ride.heartRateZoneDurationsSeconds.any { it.value > 0L }
            if (hasHrZones) {
                Spacer(modifier = Modifier.height(14.dp))
                HeartRateZonesBreakdownCard(ride = ride)
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeleteRideConfirmationDialog(
    rideTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Delete ride?",
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = getRobotoFlexFont(width = 90f, weight = 750)
            )
        },
        text = {
            Text(
                text = "This removes \"$rideTitle\" and its saved GPX/TCX files from Velo.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    view.performAppClickHaptic()
                    onConfirm()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                view.performAppClickHaptic()
                onDismiss()
            }) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RideDetailTopSection(
    route: GpxRoute?,
    isMapFullScreen: Boolean,
    onBackClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteRequest: () -> Unit,
    onOpenFullScreenMap: () -> Unit
) {
    val view = LocalView.current
    if (route != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
        ) {
            if (!isMapFullScreen) {
                VeloMapLibreCanvas(
                    route = route,
                    isOverviewMode = true,
                    showVignettes = true,
                    modifier = Modifier.fillMaxSize()
                )
            }

            DetailOverlayTopBar(
                onBackClick = onBackClick,
                onShareClick = onShareClick,
                onDeleteRequest = onDeleteRequest,
                isOverlay = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

            FilledTonalIconButton(
                onClick = {
                    view.performAppClickHaptic()
                    onOpenFullScreenMap()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "Open map full screen",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    } else {
        DetailOverlayTopBar(
            onBackClick = onBackClick,
            onShareClick = onShareClick,
            onDeleteRequest = onDeleteRequest,
            isOverlay = false,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RideTitleAndShareSection(
    title: String,
    startTimeEpochMs: Long,
    endTimeEpochMs: Long,
    onShareClick: () -> Unit
) {
    val view = LocalView.current
    val dateTimeSpan = remember(startTimeEpochMs, endTimeEpochMs) {
        val dateFmt = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val start = Date(startTimeEpochMs)
        val end = Date(endTimeEpochMs)
        "${dateFmt.format(start)} • ${timeFmt.format(start)} – ${timeFmt.format(end)}"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 28.sp,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 800),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = dateTimeSpan,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            fontFamily = getRobotoFlexFont(width = 96f, weight = 450)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = {
                view.performAppClickHaptic()
                onShareClick()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Share Ride / Strava",
                fontSize = 16.sp,
                fontFamily = getRobotoFlexFont(width = 95f, weight = 750)
            )
        }
    }
}

@Composable
private fun RideHeroStatsBento(
    ride: CompletedRide,
    route: GpxRoute?,
    unitSystem: UnitSystem
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        RideDistanceHeroCard(
            ride = ride,
            unitSystem = unitSystem
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            RideElevationBentoCard(
                elevationGainMeters = ride.elevationGainMeters,
                climbCount = route?.climbs?.size ?: 0,
                unitSystem = unitSystem,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )

            RidePerformanceBentoCard(
                ride = ride,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun RideDistanceHeroCard(
    ride: CompletedRide,
    unitSystem: UnitSystem
) {
    val isMetric = unitSystem == UnitSystem.METRIC
    val distUnit = if (isMetric) "KM" else "MI"
    val speedUnit = if (isMetric) "KM/H" else "MPH"

    val distVal = metersToDisplayDistance(ride.distanceMeters, unitSystem)
    val distStr = String.format(Locale.US, "%.2f", distStrValue(distVal))
    val avgSpdVal = kmhToDisplaySpeed(ride.avgSpeedKmh, unitSystem)
    val maxSpdVal = kmhToDisplaySpeed(ride.maxSpeedKmh, unitSystem)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(
                RoundedCornerShape(
                    topStart = 28.dp,
                    topEnd = 28.dp,
                    bottomStart = 8.dp,
                    bottomEnd = 8.dp
                )
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = "DISTANCE",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            letterSpacing = 0.6.sp,
            fontFamily = getRobotoFlexFont(width = 96f, weight = 700)
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = distStr,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 44.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 60f, weight = 750),
                    fontFeatureSettings = "tnum"
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = distUnit,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 16.sp,
                fontFamily = getRobotoFlexFont(width = 95f, weight = 700),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BentoStatItem(
                label = "DURATION",
                value = formatClockDuration(ride.durationSeconds),
                unit = ""
            )
            BentoStatItem(
                label = "AVG SPEED",
                value = String.format(Locale.US, "%.1f", avgSpdVal),
                unit = speedUnit
            )
            BentoStatItem(
                label = "MAX SPEED",
                value = String.format(Locale.US, "%.1f", maxSpdVal),
                unit = speedUnit
            )
        }
    }
}

@Composable
private fun RideElevationBentoCard(
    elevationGainMeters: Float,
    climbCount: Int,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier
) {
    val elevUnit = if (unitSystem == UnitSystem.METRIC) "M" else "FT"
    val elevVal = metersToDisplayElevation(elevationGainMeters, unitSystem).toInt()

    Column(
        modifier = modifier
            .clip(
                RoundedCornerShape(
                    topStart = 8.dp,
                    topEnd = 8.dp,
                    bottomStart = 28.dp,
                    bottomEnd = 8.dp
                )
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ELEVATION",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                letterSpacing = 0.4.sp,
                fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
            )
            Icon(
                imageVector = Icons.Default.Terrain,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "+$elevVal",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 26.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 72f, weight = 750),
                    fontFeatureSettings = "tnum"
                )
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = elevUnit,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        if (climbCount > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$climbCount climbs detected",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 92f, weight = 600),
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun RidePerformanceBentoCard(
    ride: CompletedRide,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(
                RoundedCornerShape(
                    topStart = 8.dp,
                    topEnd = 8.dp,
                    bottomStart = 8.dp,
                    bottomEnd = 28.dp
                )
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = "PERFORMANCE",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            letterSpacing = 0.4.sp,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
        )
        Spacer(modifier = Modifier.height(6.dp))
        PerformanceCompactRow(
            label = "Power",
            value = ride.avgPowerWatts?.let { "${it}W" } ?: "--",
            accent = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        PerformanceCompactRow(
            label = "Cadence",
            value = ride.avgCadenceRpm?.let { "$it rpm" } ?: "--",
            accent = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val heartAccentColor = if (isDark) HrZone4Peak else HrZone4PeakLight
        PerformanceCompactRow(
            label = "Heart",
            value = ride.avgHeartRateBpm?.let { "$it bpm" } ?: "--",
            accent = heartAccentColor
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailOverlayTopBar(
    onBackClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteRequest: () -> Unit,
    isOverlay: Boolean,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val pillBg = if (isOverlay) DarkSurfaceContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val pillTint = if (isOverlay) Color.White else MaterialTheme.colorScheme.onSurface
    val shareContentColor = if (isOverlay) DarkPrimary else MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalIconButton(
                onClick = {
                    view.performAppClickHaptic()
                    onBackClick()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = pillBg,
                    contentColor = pillTint
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Past Rides",
                    modifier = Modifier.size(21.dp)
                )
            }

            if (!isOverlay) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Indoor Ride",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 92f, weight = 700)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = {
                    view.performAppClickHaptic()
                    onShareClick()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = pillBg,
                    contentColor = shareContentColor
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share Ride",
                    modifier = Modifier.size(20.dp)
                )
            }

            FilledTonalIconButton(
                onClick = {
                    view.performAppClickHaptic()
                    onDeleteRequest()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isOverlay) DarkErrorContainer else MaterialTheme.colorScheme.errorContainer,
                    contentColor = if (isOverlay) DarkOnErrorContainer else MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Ride",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TelemetryChartsCard(
    ride: CompletedRide,
    route: GpxRoute?,
    unitSystem: UnitSystem
) {
    val view = LocalView.current
    val isMetric = unitSystem == UnitSystem.METRIC
    val neutralLineColor = MaterialTheme.colorScheme.onSurface
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val hrChartLineColor = if (isDark) HrZone4Peak else HrZone4PeakLight

    val elevationSamples = remember(route, ride.startTimeEpochMs, ride.durationSeconds, isMetric) {
        val pts = route?.points?.filter { it.elevationMeters != null }.orEmpty()
        if (pts.size < 2) {
            emptyList()
        } else {
            val totalMs = (ride.durationSeconds * 1000L).coerceAtLeast(1L)
            pts.mapIndexed { idx, pt ->
                val frac = idx.toFloat() / (pts.size - 1).coerceAtLeast(1)
                val ts = ride.startTimeEpochMs + (totalMs * frac).toLong()
                val rawElev = (pt.elevationMeters ?: 0.0).toFloat()
                TimedSample(ts, metersToDisplayElevation(rawElev, unitSystem))
            }
        }
    }
    val speedSamples = remember(ride.speedSamples, unitSystem) {
        ride.speedSamples.map {
            TimedSample(it.timestampEpochMs, kmhToDisplaySpeed(it.value, unitSystem))
        }
    }
    val hrSamples = remember(ride.heartRateSamples) {
        ride.heartRateSamples.map { TimedSample(it.timestampEpochMs, it.value.toFloat()) }
    }
    val powerSamples = remember(ride.powerSamples) {
        ride.powerSamples.map { TimedSample(it.timestampEpochMs, it.value.toFloat()) }
    }
    val cadenceSamples = remember(ride.cadenceSamples) {
        ride.cadenceSamples.map { TimedSample(it.timestampEpochMs, it.value.toFloat()) }
    }

    val charts = remember(
        elevationSamples,
        speedSamples,
        hrSamples,
        powerSamples,
        cadenceSamples,
        isMetric,
        neutralLineColor
    ) {
        buildList {
            if (elevationSamples.size >= 2) {
                add(
                    TelemetryStreamChartConfig(
                        title = "ELEVATION",
                        samples = elevationSamples,
                        lineColor = neutralLineColor,
                        unit = if (isMetric) "m" else "ft",
                        decimals = 0
                    )
                )
            }
            if (speedSamples.size >= 2) {
                add(
                    TelemetryStreamChartConfig(
                        title = "SPEED",
                        samples = speedSamples,
                        lineColor = neutralLineColor,
                        unit = if (isMetric) "km/h" else "mph",
                        decimals = 1
                    )
                )
            }
            if (hrSamples.size >= 2) {
                add(
                    TelemetryStreamChartConfig(
                        title = "HEART RATE",
                        samples = hrSamples,
                        lineColor = hrChartLineColor,
                        unit = "bpm",
                        decimals = 0,
                        showHrZonesLegend = true
                    )
                )
            }
            if (powerSamples.size >= 2) {
                add(
                    TelemetryStreamChartConfig(
                        title = "POWER",
                        samples = powerSamples,
                        lineColor = neutralLineColor,
                        unit = "W",
                        decimals = 0
                    )
                )
            }
            if (cadenceSamples.size >= 2) {
                add(
                    TelemetryStreamChartConfig(
                        title = "CADENCE",
                        samples = cadenceSamples,
                        lineColor = neutralLineColor,
                        unit = "rpm",
                        decimals = 0
                    )
                )
            }
        }
    }

    if (charts.isEmpty()) return

    var fullScreenChart by remember { mutableStateOf<TelemetryStreamChartConfig?>(null) }
    fullScreenChart?.let { activeChart ->
        FullScreenChartDialog(
            title = activeChart.title,
            samples = activeChart.samples,
            lineColor = activeChart.lineColor,
            unit = activeChart.unit,
            decimals = activeChart.decimals,
            showHrZonesLegend = activeChart.showHrZonesLegend,
            onDismiss = { fullScreenChart = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "TELEMETRY STREAMS",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            letterSpacing = 0.6.sp,
            fontFamily = getRobotoFlexFont(width = 96f, weight = 700)
        )

        charts.forEach { chart ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = chart.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        letterSpacing = 0.5.sp,
                        fontFamily = getRobotoFlexFont(width = 92f, weight = 750)
                    )
                    FilledTonalIconButton(
                        onClick = {
                            view.performAppClickHaptic()
                            fullScreenChart = chart
                        },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInFull,
                            contentDescription = "Open ${chart.title} full screen",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                RideTelemetryChartCanvas(
                    samples = chart.samples,
                    lineColor = chart.lineColor,
                    unit = chart.unit,
                    decimals = chart.decimals,
                    seriesTitle = chart.title
                )

                if (chart.showHrZonesLegend) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HeartRateZoneLegendRow()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FullScreenMapDialog(
    route: GpxRoute,
    title: String,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VeloMapLibreCanvas(
                route = route,
                isOverviewMode = true,
                showVignettes = false,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 700),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
                FilledTonalIconButton(
                    onClick = {
                        view.performAppClickHaptic()
                        onDismiss()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close full screen map"
                    )
                }
            }
        }
    }
}

@Composable
private fun HeartRateZonesBreakdownCard(ride: CompletedRide) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val z1Color = if (isDark) HrZone1Warmup else HrZone1WarmupLight
    val z2Color = if (isDark) HrZone2Aerobic else HrZone2AerobicLight
    val z3Color = if (isDark) HrZone3Cardio else HrZone3CardioLight
    val z4Color = if (isDark) HrZone4Peak else HrZone4PeakLight
    val totalZoneSeconds = ride.heartRateZoneDurationsSeconds.values.sum().coerceAtLeast(1L)
    val warmupSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.WARMUP] ?: 0L
    val aerobicSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.AEROBIC] ?: 0L
    val cardioSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.CARDIO] ?: 0L
    val peakSecs = ride.heartRateZoneDurationsSeconds[HeartRateZone.PEAK] ?: 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(18.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "HEART RATE ZONES",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                letterSpacing = 0.5.sp,
                fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
            )
            ride.avgHeartRateBpm?.let { avgHr ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = z4Color,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Avg $avgHr bpm",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        style = TextStyle(
                            fontFamily = getRobotoFlexFont(width = 92f, weight = 600),
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1
                    )
                    ride.maxHeartRateBpm?.let { maxHr ->
                        Text(
                            text = " • Max $maxHr",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            style = TextStyle(
                                fontFamily = getRobotoFlexFont(width = 92f, weight = 500),
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (warmupSecs > 0L) {
                Box(
                    modifier = Modifier
                        .weight(warmupSecs.toFloat() / totalZoneSeconds)
                        .fillMaxSize()
                        .background(z1Color)
                )
            }
            if (aerobicSecs > 0L) {
                Box(
                    modifier = Modifier
                        .weight(aerobicSecs.toFloat() / totalZoneSeconds)
                        .fillMaxSize()
                        .background(z2Color)
                )
            }
            if (cardioSecs > 0L) {
                Box(
                    modifier = Modifier
                        .weight(cardioSecs.toFloat() / totalZoneSeconds)
                        .fillMaxSize()
                        .background(z3Color)
                )
            }
            if (peakSecs > 0L) {
                Box(
                    modifier = Modifier
                        .weight(peakSecs.toFloat() / totalZoneSeconds)
                        .fillMaxSize()
                        .background(z4Color)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        ZoneRow("Zone 1: Warmup", z1Color, warmupSecs, totalZoneSeconds)
        Spacer(modifier = Modifier.height(6.dp))
        ZoneRow("Zone 2: Aerobic", z2Color, aerobicSecs, totalZoneSeconds)
        Spacer(modifier = Modifier.height(6.dp))
        ZoneRow("Zone 3: Cardio", z3Color, cardioSecs, totalZoneSeconds)
        Spacer(modifier = Modifier.height(6.dp))
        ZoneRow("Zone 4: Peak", z4Color, peakSecs, totalZoneSeconds)
    }
}

@Composable
private fun ZoneRow(
    label: String,
    color: Color,
    seconds: Long,
    totalSeconds: Long
) {
    val mins = seconds / 60L
    val secs = seconds % 60L
    val pct = ((seconds.toFloat() / totalSeconds.toFloat()) * 100f).toInt()
    val timeText = if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"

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
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp
            )
        }
        Text(
            text = "$timeText ($pct%)",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun BentoStatItem(
    label: String,
    value: String,
    unit: String
) {
    Column {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            letterSpacing = 0.4.sp,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 22.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 76f, weight = 700),
                    fontFeatureSettings = "tnum"
                )
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun PerformanceCompactRow(
    label: String,
    value: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp
        )
        Text(
            text = value,
            color = accent,
            fontSize = 15.sp,
            style = TextStyle(
                fontFamily = getRobotoFlexFont(width = 88f, weight = 700),
                fontFeatureSettings = "tnum"
            )
        )
    }
}

private fun distStrValue(v: Double): Double = v.coerceAtLeast(0.0)

private fun formatClockDuration(seconds: Long): String {
    val hours = seconds / 3600L
    val mins = (seconds % 3600L) / 60L
    val secs = seconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
