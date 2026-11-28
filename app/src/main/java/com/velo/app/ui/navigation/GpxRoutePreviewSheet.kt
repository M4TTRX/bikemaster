@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "LongParameterList")

package com.velo.app.ui.navigation

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.ui.map.VeloMapLibreCanvas
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import java.util.Locale

@Composable
fun GpxRoutePreviewScreen(
    route: GpxRoute,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    isInspectingActiveRoute: Boolean = false,
    onRemoveRoute: (() -> Unit)? = null,
    onSwitchRoute: (() -> Unit)? = null
) {
    BackHandler(onBack = onCancel)
    val view = LocalView.current

    val totalDistKm = String.format(Locale.US, "%.1f", route.totalDistanceMeters / 1000.0)
    val totalGainM = route.totalElevationGainMeters.toInt()
    val estHours = route.estimatedDurationSeconds / 3600
    val estMinutes = (route.estimatedDurationSeconds % 3600) / 60
    val estDurationText = if (estHours > 0) "~${estHours}h ${estMinutes}m" else "~${estMinutes}m"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Overview Map Canvas showing full route bounding box
        VeloMapLibreCanvas(
            route = route,
            isOverviewMode = true,
            showVignettes = false,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Bar with back button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E2125))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = Color.White),
                        onClick = {
                            view.performAppClickHaptic()
                            onCancel()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Cancel Preview",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = "Route Preview",
                color = Color.White,
                fontSize = 18.sp,
                fontFamily = getRobotoFlexFont(width = 100f, weight = 700)
            )
        }

        // 3. Bottom Preview Card Overlay (#141416 surface)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(0xFF141416))
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Route Title & Climb Count Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = route.name,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontFamily = getRobotoFlexFont(width = 96f, weight = 800),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val climbBadgeText = if (route.climbs.isNotEmpty()) {
                        "${route.climbs.size} Climbs"
                    } else {
                        "Flat Route"
                    }
                    val climbBadgeColor = if (route.climbs.isNotEmpty()) {
                        Color(0xFFF97316)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1E2125))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = climbBadgeText,
                            color = climbBadgeColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "$totalDistKm km • +$totalGainM m gain",
                    color = Color(0xFFA3A3A3),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 3-Column Summary Card (DISTANCE, ELEV GAIN, EST. TIME)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1E2125))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "DISTANCE",
                            color = Color(0xFFA3A3A3),
                            fontSize = 14.sp,
                            fontFamily = getRobotoFlexFont(width = 86f, weight = 700),
                            letterSpacing = 0.4.sp
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = totalDistKm,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontFamily = getRobotoFlexFont(width = 65f, weight = 700)
                            )
                            Text(
                                text = " km",
                                color = Color(0xFFA3A3A3),
                                fontSize = 14.sp
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "ELEV GAIN",
                            color = Color(0xFFA3A3A3),
                            fontSize = 14.sp,
                            fontFamily = getRobotoFlexFont(width = 86f, weight = 700),
                            letterSpacing = 0.4.sp
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "+$totalGainM",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontFamily = getRobotoFlexFont(width = 65f, weight = 700)
                            )
                            Text(
                                text = " m",
                                color = Color(0xFFA3A3A3),
                                fontSize = 14.sp
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "EST. TIME",
                            color = Color(0xFFA3A3A3),
                            fontSize = 14.sp,
                            fontFamily = getRobotoFlexFont(width = 86f, weight = 700),
                            letterSpacing = 0.4.sp
                        )
                        Text(
                            text = estDurationText,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontFamily = getRobotoFlexFont(width = 65f, weight = 700)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Elevation Profile Section Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ELEVATION & CLIMBS",
                        color = Color(0xFFA3A3A3),
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 88f, weight = 700),
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = "Orange = Hills",
                        color = Color(0xFFF97316),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // ElevationProfileCanvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(76.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1E2125))
                        .padding(8.dp)
                ) {
                    ElevationProfileCanvas(
                        points = route.points,
                        climbs = route.climbs,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Action Buttons: [Cancel/Remove] + [Confirm/Change Route]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isInspectingActiveRoute && onRemoveRoute != null) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3A1D1D))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = Color(0xFFFFDAD6)),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onRemoveRoute()
                                    }
                                )
                                .padding(horizontal = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Remove",
                                color = Color(0xFFFFDAD6),
                                fontSize = 15.sp,
                                fontFamily = getRobotoFlexFont(width = 96f, weight = 700)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = MaterialTheme.colorScheme.onPrimary),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        (onSwitchRoute ?: onConfirm)()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "CHANGE ROUTE",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 15.sp,
                                fontFamily = getRobotoFlexFont(width = 96f, weight = 800),
                                letterSpacing = 0.8.sp
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E2125))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = Color(0xFFE2E2E6)),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onCancel()
                                    }
                                )
                                .padding(horizontal = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                color = Color(0xFFE2E2E6),
                                fontSize = 15.sp,
                                fontFamily = getRobotoFlexFont(width = 96f, weight = 700)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = MaterialTheme.colorScheme.onPrimary),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onConfirm()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "CONFIRM ROUTE",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 15.sp,
                                fontFamily = getRobotoFlexFont(width = 96f, weight = 800),
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
