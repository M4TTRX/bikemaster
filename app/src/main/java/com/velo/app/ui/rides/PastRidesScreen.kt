@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "LongParameterList", "CyclomaticComplexMethod")

package com.velo.app.ui.rides

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.NormalizedPoint
import com.velo.app.model.PastRideSummary
import com.velo.app.model.UnitSystem
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.viewmodel.PastRideDetailState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val METERS_PER_KM = 1000.0
private const val KM_TO_MILES = 0.621371
private const val METERS_TO_FEET = 3.28084f

private sealed interface PastRideListEntry {
    data class MonthHeader(val label: String) : PastRideListEntry
    data class RideItem(
        val ride: PastRideSummary,
        val isFirstInGroup: Boolean,
        val isLastInGroup: Boolean
    ) : PastRideListEntry
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PastRidesPage(
    rides: List<PastRideSummary>,
    detailState: PastRideDetailState,
    unitSystem: UnitSystem,
    onBackToDashboard: () -> Unit,
    onSelectRide: (String) -> Unit,
    onCloseDetail: () -> Unit,
    onShareRide: (String) -> Unit,
    onDeleteRide: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = detailState,
        contentKey = { state ->
            when (state) {
                is PastRideDetailState.Closed -> "list"
                is PastRideDetailState.Loading -> "loading-${state.rideId}"
                is PastRideDetailState.Content -> "content-${state.ride.id}"
                is PastRideDetailState.Error -> "error"
            }
        },
        transitionSpec = {
            if (targetState !is PastRideDetailState.Closed) {
                (slideInHorizontally(spatialSpec) { it / 3 } + fadeIn(fadeSpec) +
                    scaleIn(initialScale = 0.96f)) togetherWith
                    fadeOut(fadeSpec)
            } else {
                fadeIn(fadeSpec) togetherWith
                    (slideOutHorizontally(spatialSpec) { it / 3 } + fadeOut(fadeSpec))
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "PastRidesPageTransition"
    ) { state ->
        when (state) {
            is PastRideDetailState.Closed -> {
                PastRidesListScreen(
                    rides = rides,
                    unitSystem = unitSystem,
                    onBackToDashboard = onBackToDashboard,
                    onRideClick = onSelectRide,
                    onShareClick = onShareRide
                )
            }
            is PastRideDetailState.Loading,
            is PastRideDetailState.Content,
            is PastRideDetailState.Error -> {
                PastRideDetailScreen(
                    detailState = state,
                    unitSystem = unitSystem,
                    onBackClick = onCloseDetail,
                    onShareClick = onShareRide,
                    onDeleteClick = onDeleteRide
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PastRidesListScreen(
    rides: List<PastRideSummary>,
    unitSystem: UnitSystem,
    onBackToDashboard: () -> Unit,
    onRideClick: (String) -> Unit,
    onShareClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val groupedEntries = remember(rides) { buildGroupedRideEntries(rides) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = {
                        view.performAppClickHaptic()
                        onBackToDashboard()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Cockpit",
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = "Past Rides",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 32.sp,
                    fontFamily = getRobotoFlexFont(width = 88f, weight = 800)
                )
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                val rideLabel = if (rides.size == 1) "1 ride" else "${rides.size} rides"
                Text(
                    text = rideLabel,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp,
                    style = TextStyle(
                        fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        if (rides.isEmpty()) {
            PastRidesEmptyState(
                onReturnClick = onBackToDashboard,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                item(key = "logbook-hero") {
                    LogbookHeroCluster(
                        rides = rides,
                        unitSystem = unitSystem
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                itemsIndexed(
                    items = groupedEntries,
                    key = { _, entry ->
                        when (entry) {
                            is PastRideListEntry.MonthHeader -> "hdr-${entry.label}"
                            is PastRideListEntry.RideItem -> "ride-${entry.ride.id}"
                        }
                    }
                ) { _, entry ->
                    when (entry) {
                        is PastRideListEntry.MonthHeader -> {
                            Text(
                                text = entry.label.uppercase(Locale.getDefault()),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp,
                                letterSpacing = 0.8.sp,
                                fontFamily = getRobotoFlexFont(width = 96f, weight = 700),
                                modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp)
                            )
                        }
                        is PastRideListEntry.RideItem -> {
                            ExpressiveRideListCard(
                                ride = entry.ride,
                                unitSystem = unitSystem,
                                isFirstInGroup = entry.isFirstInGroup,
                                isLastInGroup = entry.isLastInGroup,
                                onClick = { onRideClick(entry.ride.id) },
                                onShareClick = { onShareClick(entry.ride.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogbookHeroCluster(
    rides: List<PastRideSummary>,
    unitSystem: UnitSystem
) {
    val isMetric = unitSystem == UnitSystem.METRIC
    val totalDistMeters = remember(rides) { rides.sumOf { it.distanceMeters } }
    val totalDurationSeconds = remember(rides) { rides.sumOf { it.durationSeconds } }
    val totalElevationMeters = remember(rides) { rides.sumOf { it.elevationGainMeters.toDouble() }.toFloat() }

    val distVal = (totalDistMeters / METERS_PER_KM) * if (isMetric) 1.0 else KM_TO_MILES
    val distText = String.format(Locale.US, "%.1f", distVal)
    val distUnit = if (isMetric) "KM" else "MI"

    val elevVal = if (isMetric) totalElevationMeters.toInt() else (totalElevationMeters * METERS_TO_FEET).toInt()
    val elevUnit = if (isMetric) "m" else "ft"

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = "LOGBOOK TOTAL",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    letterSpacing = 0.6.sp,
                    fontFamily = getRobotoFlexFont(width = 96f, weight = 700)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = distText,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 40.sp,
                        style = TextStyle(
                            fontFamily = getRobotoFlexFont(width = 62f, weight = 750),
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = distUnit,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 16.sp,
                        fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 28.dp, bottomEnd = 8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column {
                    Text(
                        text = "TIME RIDDEN",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp,
                        fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatCompactDuration(totalDurationSeconds),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 20.sp,
                        style = TextStyle(
                            fontFamily = getRobotoFlexFont(width = 80f, weight = 700),
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column {
                    Text(
                        text = "ELEVATION GAIN",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp,
                        fontFamily = getRobotoFlexFont(width = 88f, weight = 700)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "+$elevVal $elevUnit",
                        color = Color(0xFF4ADE80),
                        fontSize = 20.sp,
                        style = TextStyle(
                            fontFamily = getRobotoFlexFont(width = 80f, weight = 700),
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ExpressiveRideListCard(
    ride: PastRideSummary,
    unitSystem: UnitSystem,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onClick: () -> Unit,
    onShareClick: () -> Unit
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    val topRadius by animateDpAsState(
        targetValue = if (isPressed || isFirstInGroup) 26.dp else 8.dp,
        animationSpec = spatialSpec,
        label = "RideCardTopRadius"
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (isPressed || isLastInGroup) 26.dp else 8.dp,
        animationSpec = spatialSpec,
        label = "RideCardBottomRadius"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = scaleSpec,
        label = "RideCardPressScale"
    )

    val shape = RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = bottomRadius,
        bottomEnd = bottomRadius
    )

    val isMetric = unitSystem == UnitSystem.METRIC
    val distVal = (ride.distanceMeters / METERS_PER_KM) * if (isMetric) 1.0 else KM_TO_MILES
    val distText = String.format(Locale.US, "%.1f", distVal)
    val distUnit = if (isMetric) "KM" else "MI"
    val speedVal = if (isMetric) ride.avgSpeedKmh else ride.avgSpeedKmh * KM_TO_MILES.toFloat()
    val speedText = String.format(Locale.US, "%.1f %s", speedVal, if (isMetric) "km/h" else "mph")
    val elevVal = if (isMetric) {
        ride.elevationGainMeters.toInt()
    } else {
        (ride.elevationGainMeters * METERS_TO_FEET).toInt()
    }
    val elevText = "+$elevVal ${if (isMetric) "m" else "ft"}"
    val formattedDate = remember(ride.startTimeEpochMs) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(ride.startTimeEpochMs))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = MaterialTheme.colorScheme.primary),
                onClick = {
                    view.performAppClickHaptic()
                    onClick()
                }
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ride.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 750),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formattedDate,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontFamily = getRobotoFlexFont(width = 95f, weight = 450)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = distText,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 34.sp,
                        style = TextStyle(
                            fontFamily = getRobotoFlexFont(width = 64f, weight = 750),
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = distUnit,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        fontFamily = getRobotoFlexFont(width = 95f, weight = 700),
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RouteSparklineBadge(
                    hasGpsTrack = ride.hasGpsTrack,
                    points = ride.sparklinePoints
                )

                FilledTonalIconButton(
                    onClick = {
                        view.performAppClickHaptic()
                        onShareClick()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share ${ride.title}",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactRideChip(
                icon = Icons.Default.Timer,
                text = formatCompactDuration(ride.durationSeconds)
            )
            CompactRideChip(
                icon = Icons.Default.Speed,
                text = speedText
            )
            CompactRideChip(
                icon = Icons.Default.Terrain,
                text = elevText,
                tint = Color(0xFF4ADE80)
            )
            ride.avgPowerWatts?.takeIf { it > 0 }?.let { watts ->
                CompactRideChip(
                    icon = Icons.Default.Bolt,
                    text = "${watts}W",
                    tint = Color(0xFFFACC15)
                )
            }
        }
    }
}

@Composable
private fun RouteSparklineBadge(
    hasGpsTrack: Boolean,
    points: List<NormalizedPoint>
) {
    val trackColor = MaterialTheme.colorScheme.primary
    val endpointColor = Color(0xFF4ADE80)

    Box(
        modifier = Modifier
            .size(width = 62.dp, height = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(7.dp),
        contentAlignment = Alignment.Center
    ) {
        if (hasGpsTrack && points.size >= 2) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(points[0].x * w, points[0].y * h)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x * w, points[i].y * h)
                    }
                }
                drawPath(
                    path = path,
                    color = trackColor,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                drawCircle(
                    color = endpointColor,
                    radius = 2.5.dp.toPx(),
                    center = Offset(points.first().x * w, points.first().y * h)
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.5.dp.toPx(),
                    center = Offset(points.last().x * w, points.last().y * h)
                )
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                contentDescription = "Indoor Ride",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CompactRideChip(
    icon: ImageVector,
    text: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            style = TextStyle(
                fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PastRidesEmptyState(
    onReturnClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "No past rides yet",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 22.sp,
                fontFamily = getRobotoFlexFont(width = 90f, weight = 800)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Finish a ride on the cockpit and save it to view route maps, " +
                    "telemetry charts, and Strava exports here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                lineHeight = 22.sp
            )

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = {
                    view.performAppClickHaptic()
                    onReturnClick()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.height(52.dp)
            ) {
                Text(
                    text = "Back to Cockpit",
                    fontFamily = getRobotoFlexFont(width = 95f, weight = 700),
                    fontSize = 16.sp
                )
            }
        }
    }
}

private fun buildGroupedRideEntries(rides: List<PastRideSummary>): List<PastRideListEntry> {
    if (rides.isEmpty()) return emptyList()
    val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    val entries = mutableListOf<PastRideListEntry>()
    val grouped = linkedMapOf<String, MutableList<PastRideSummary>>()

    for (ride in rides) {
        val monthKey = monthFormat.format(Date(ride.startTimeEpochMs))
        grouped.getOrPut(monthKey) { mutableListOf() }.add(ride)
    }

    for ((monthLabel, monthRides) in grouped) {
        entries.add(PastRideListEntry.MonthHeader(monthLabel))
        monthRides.forEachIndexed { index, ride ->
            entries.add(
                PastRideListEntry.RideItem(
                    ride = ride,
                    isFirstInGroup = index == 0,
                    isLastInGroup = index == monthRides.lastIndex
                )
            )
        }
    }
    return entries
}

internal fun formatCompactDuration(durationSeconds: Long): String {
    val hours = durationSeconds / 3600L
    val minutes = (durationSeconds % 3600L) / 60L
    val secs = durationSeconds % 60L
    return when {
        hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
        else -> String.format(Locale.US, "%dm %02ds", minutes, secs)
    }
}
