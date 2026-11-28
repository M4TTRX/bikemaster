@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.dashboard

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.velo.app.data.PairedBleDevice
import com.velo.app.data.SettingsRepository
import com.velo.app.model.MetricType
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.DynamicTopRowState
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxRouteSummary
import com.velo.app.model.gpx.RouteNavigationState
import com.velo.app.ui.components.BottomActionControls
import com.velo.app.ui.components.BottomMetricsGrid
import com.velo.app.ui.components.HeartRateZoneCapsules
import com.velo.app.ui.components.SensorStatusDialog
import com.velo.app.ui.components.SpeedDisplay
import com.velo.app.ui.components.TileCustomizationSheet
import com.velo.app.ui.components.TopConnectionPills
import com.velo.app.ui.map.VeloMapLibreCanvas
import com.velo.app.ui.navigation.GpxRoutePreviewScreen
import com.velo.app.ui.navigation.RouteSourceSheet

@Composable
fun RideDashboardScreen(
    telemetry: RideTelemetry,
    unitSystem: UnitSystem,
    rideStatus: RideStatus,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onFinishClick: () -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    onDismissError: () -> Unit = {},
    cockpitTiles: List<MetricType> = SettingsRepository.DEFAULT_TILES,
    cockpitTileSources: Map<Int, String> = emptyMap(),
    pairedDevices: List<PairedBleDevice> = emptyList(),
    isWearOsConnected: Boolean = false,
    onAddSensorsClick: () -> Unit = {},
    onTileConfigured: (slotIndex: Int, metricType: MetricType, sourceId: String?) -> Unit = { _, _, _ -> },
    activeRoute: GpxRoute? = null,
    previewRoute: GpxRoute? = null,
    savedRoutes: List<GpxRouteSummary> = emptyList(),
    navigationState: RouteNavigationState? = null,
    onImportGpxUri: (Uri) -> Unit = {},
    onSelectSavedRoute: (String) -> Unit = {},
    onLoadSampleRoute: () -> Unit = {},
    onDeleteSavedRoute: (String) -> Unit = {},
    onConfirmPreviewRoute: () -> Unit = {},
    onCancelPreviewRoute: () -> Unit = {},
    onClearActiveRoute: () -> Unit = {},
    onInspectActiveRoute: () -> Unit = {},
    onImportKomootUrl: (suspend (String) -> Result<GpxRoute>)? = null
) {
    val effectiveCockpitTiles = remember(cockpitTiles) {
        if (cockpitTiles.size >= 6) cockpitTiles else SettingsRepository.DEFAULT_TILES
    }

    var customizingTileIndex by remember { mutableStateOf<Int?>(null) }
    var showSensorStatusDialog by remember { mutableStateOf(false) }
    var showRoutePickerSheet by remember { mutableStateOf(false) }

    val hasActiveRoute = activeRoute != null
    val mapHeight by animateDpAsState(
        targetValue = if (hasActiveRoute) 445.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "mapHeight"
    )

    LaunchedEffect(previewRoute) {
        if (previewRoute != null) {
            showRoutePickerSheet = false
            customizingTileIndex = null
            showSensorStatusDialog = false
        }
    }

    if (showRoutePickerSheet) {
        RouteSourceSheet(
            savedRoutes = savedRoutes,
            onImportGpxUri = { uri ->
                showRoutePickerSheet = false
                onImportGpxUri(uri)
            },
            onLoadSampleRoute = {
                showRoutePickerSheet = false
                onLoadSampleRoute()
            },
            onSelectSavedRoute = { routeId ->
                showRoutePickerSheet = false
                onSelectSavedRoute(routeId)
            },
            onDeleteSavedRoute = onDeleteSavedRoute,
            onDismissRequest = { showRoutePickerSheet = false },
            onImportKomootUrl = onImportKomootUrl
        )
    }

    customizingTileIndex?.let { slotIndex ->
        val currentMetric = effectiveCockpitTiles.getOrElse(slotIndex) { MetricType.CADENCE }
        val currentSource = cockpitTileSources[slotIndex]
        TileCustomizationSheet(
            slotIndex = slotIndex,
            currentMetric = currentMetric,
            currentSourceId = currentSource,
            pairedDevices = pairedDevices,
            allCockpitTiles = effectiveCockpitTiles,
            onSave = { metric, sourceId ->
                onTileConfigured(slotIndex, metric, sourceId)
                customizingTileIndex = null
            },
            onDismiss = {
                customizingTileIndex = null
            }
        )
    }

    if (showSensorStatusDialog) {
        SensorStatusDialog(
            telemetry = telemetry,
            pairedDevices = pairedDevices,
            isWearOsConnected = isWearOsConnected,
            onAddSensorsClick = {
                showSensorStatusDialog = false
                onAddSensorsClick()
            },
            onDismiss = {
                showSensorStatusDialog = false
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
    ) {
        // 1. Background Map Canvas (Bleeds edge-to-edge behind status bar & header)
        if (hasActiveRoute && mapHeight > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(mapHeight)
                    .align(Alignment.TopCenter)
            ) {
                VeloMapLibreCanvas(
                    route = activeRoute,
                    navigationState = navigationState,
                    riderLatitude = telemetry.latitude,
                    riderLongitude = telemetry.longitude,
                    bearingDegrees = telemetry.bearingDegrees,
                    isOverviewMode = false,
                    showVignettes = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Cockpit HUD Content Column
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                // Extra safe top padding to guarantee clearing the punch-hole camera
                .padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP SECTION: Error banner, Route Pill & Connection Pills, Off-Course Banner, HR Shelf
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedVisibility(
                    visible = errorMessage != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    errorMessage?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onDismissError) {
                                    Text(
                                        text = "DISMISS",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                // Top Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AnimatedVisibility(
                        visible = hasActiveRoute,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally()
                    ) {
                        activeRoute?.let { route ->
                            val isClimbing = navigationState?.topRowState is DynamicTopRowState.InClimb
                            val dotColor = if (isClimbing) Color(0xFFF97316) else MaterialTheme.colorScheme.primary
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF1E2125),
                                modifier = Modifier
                                    .height(34.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(color = Color.White),
                                        onClick = onInspectActiveRoute
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = route.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFE2E2E6),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (!hasActiveRoute && rideStatus != RideStatus.IDLE) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1E2125),
                            modifier = Modifier
                                .height(34.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = MaterialTheme.colorScheme.primary),
                                    onClick = { showRoutePickerSheet = true }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Map,
                                    contentDescription = "Load Route",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Route",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE2E2E6)
                                )
                            }
                        }
                    } else if (!hasActiveRoute) {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    TopConnectionPills(
                        isGpsActive = telemetry.isGpsActive,
                        isHeartRateConnected = telemetry.isHeartRateConnected,
                        isBleCadenceConnected = telemetry.isBleCadenceConnected,
                        isBleSpeedConnected = telemetry.isBleSpeedConnected,
                        isBlePowerConnected = telemetry.isBlePowerConnected,
                        onPillClick = { showSensorStatusDialog = true }
                    )
                }

                // Animated Off-Course Alert Banner
                AnimatedVisibility(
                    visible = navigationState?.isOffCourse == true,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF5A1D1D),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "⚠ OFF COURSE",
                                    fontWeight = FontWeight.Black,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFFDAD6)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val distM = navigationState?.offCourseDistanceMeters?.toInt() ?: 0
                                Text(
                                    text = "${distM}m away",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFFDAD6).copy(alpha = 0.9f)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF3B1212)
                            ) {
                                Text(
                                    text = "◄ REJOIN",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFFDAD6),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Full-width HeartRateZoneCapsules (only in No-Map mode when HR connected)
                AnimatedVisibility(
                    visible = !hasActiveRoute && telemetry.isHeartRateConnected,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HeartRateZoneCapsules(
                            heartRateBpm = telemetry.heartRateBpm,
                            zone = telemetry.heartRateZone,
                            compactHud = false
                        )
                    }
                }
            }

            // MIDDLE HERO SECTION
            if (!hasActiveRoute) {
                // Centered Colossal Speedometer
                SpeedDisplay(
                    speedValue = telemetry.speedKmh,
                    unitSystem = unitSystem,
                    compactMode = false,
                    modifier = Modifier.weight(1f)
                )
            } else {
                // In Map mode, map is visible behind. Leave upper area unobstructed,
                // and float Speed + Compact HR capsules at the bottom edge of the map container
                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    SpeedDisplay(
                        speedValue = telemetry.speedKmh,
                        unitSystem = unitSystem,
                        compactMode = true
                    )
                    if (telemetry.isHeartRateConnected) {
                        HeartRateZoneCapsules(
                            heartRateBpm = telemetry.heartRateBpm,
                            zone = telemetry.heartRateZone,
                            compactHud = true,
                            isClimbing = navigationState?.topRowState is DynamicTopRowState.InClimb
                        )
                    }
                }
            }

            // BOTTOM SECTION: 3x2 Metrics Grid & Action Controls
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                BottomMetricsGrid(
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    tiles = effectiveCockpitTiles,
                    onTileLongClick = { slotIndex ->
                        customizingTileIndex = slotIndex
                    },
                    activeRoute = activeRoute,
                    navigationState = navigationState,
                    expandVertically = hasActiveRoute,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                BottomActionControls(
                    rideStatus = rideStatus,
                    hasActiveRoute = hasActiveRoute,
                    onLoadRouteClick = { showRoutePickerSheet = true },
                    onRemoveRouteClick = onClearActiveRoute,
                    onStartClick = onStartClick,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onFinishClick = onFinishClick,
                    onResetClick = onResetClick
                )

                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        // Layer 3: Route Preview Full Screen Overlay
        AnimatedVisibility(
            visible = previewRoute != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it })
        ) {
            previewRoute?.let { route ->
                val isInspectingActive = activeRoute?.id == route.id
                GpxRoutePreviewScreen(
                    route = route,
                    onCancel = onCancelPreviewRoute,
                    onConfirm = onConfirmPreviewRoute,
                    isInspectingActiveRoute = isInspectingActive,
                    onRemoveRoute = {
                        onCancelPreviewRoute()
                        onClearActiveRoute()
                    },
                    onSwitchRoute = {
                        onCancelPreviewRoute()
                        showRoutePickerSheet = true
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

