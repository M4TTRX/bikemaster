@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic

/**
 * Unified Top Sensor Status Pill positioned at the top right of the cockpit.
 * Inspired by Stock Android's privacy indicator chips (e.g., Camera + Location markers in a single pill).
 * Displays active sensor icons in neutral colors inside subtle circular badges, followed by a chevron right arrow.
 * Tapping triggers [onPillClick] to expand the full animated sensor status list.
 */
@Composable
fun TopConnectionPills(
    isGpsActive: Boolean,
    isHeartRateConnected: Boolean,
    modifier: Modifier = Modifier,
    isBleCadenceConnected: Boolean = false,
    isBleSpeedConnected: Boolean = false,
    isBlePowerConnected: Boolean = false,
    onPillClick: () -> Unit = {}
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillScale"
    )

    val hasAnyActiveSensor = isGpsActive || isHeartRateConnected ||
        isBleCadenceConnected || isBleSpeedConnected || isBlePowerConnected

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .scale(scale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null
                ) {
                    view.performAppClickHaptic()
                    onPillClick()
                }
                .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.animateContentSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasAnyActiveSensor) {
                    if (isGpsActive) {
                        SensorPillIconBadge(
                            icon = Icons.Default.LocationOn,
                            contentDescription = "GPS Active"
                        )
                    }
                    if (isHeartRateConnected) {
                        SensorPillIconBadge(
                            icon = Icons.Default.Favorite,
                            contentDescription = "Heart Rate Connected"
                        )
                    }
                    if (isBleCadenceConnected || isBleSpeedConnected) {
                        SensorPillIconBadge(
                            icon = Icons.AutoMirrored.Filled.DirectionsBike,
                            contentDescription = "Cadence & Speed Connected"
                        )
                    }
                    if (isBlePowerConnected) {
                        SensorPillIconBadge(
                            icon = Icons.Default.Bolt,
                            contentDescription = "Power Meter Connected"
                        )
                    }
                } else {
                    // Muted placeholder so user can always tap the top-right pill to open dialog & add sensors
                    SensorPillIconBadge(
                        icon = Icons.Default.Sensors,
                        contentDescription = "No Sensors Connected"
                    )
                    Text(
                        text = "Sensors",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontFamily = getRobotoFlexFont(width = 88f, weight = 600)
                    )
                }

                // Trailing chevron right affordance (like stock Android privacy chip)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Show connected sensors",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Neutral-tinted circular icon badge inside the top-right pill.
 */
@Composable
private fun SensorPillIconBadge(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(15.dp)
        )
    }
}
