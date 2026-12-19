@file:Suppress(
    "MagicNumber",
    "LongMethod",
    "FunctionNaming",
    "CyclomaticComplexMethod"
)

package com.velo.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.HeartRateZone
import com.velo.app.ui.theme.HrInactiveCapsule
import com.velo.app.ui.theme.HrInactiveCapsuleLight
import com.velo.app.ui.theme.HrZone1Warmup
import com.velo.app.ui.theme.HrZone1WarmupLight
import com.velo.app.ui.theme.HrZone2Aerobic
import com.velo.app.ui.theme.HrZone2AerobicLight
import com.velo.app.ui.theme.HrZone3Cardio
import com.velo.app.ui.theme.HrZone3CardioLight
import com.velo.app.ui.theme.HrZone4Peak
import com.velo.app.ui.theme.HrZone4PeakLight
import com.velo.app.ui.theme.getRobotoFlexFont
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val DarkHrZoneList = listOf(
    HeartRateZone.WARMUP to HrZone1Warmup,
    HeartRateZone.AEROBIC to HrZone2Aerobic,
    HeartRateZone.CARDIO to HrZone3Cardio,
    HeartRateZone.PEAK to HrZone4Peak
)

private val LightHrZoneList = listOf(
    HeartRateZone.WARMUP to HrZone1WarmupLight,
    HeartRateZone.AEROBIC to HrZone2AerobicLight,
    HeartRateZone.CARDIO to HrZone3CardioLight,
    HeartRateZone.PEAK to HrZone4PeakLight
)

@Composable
fun HeartRateZoneCapsules(
    heartRateBpm: Int,
    zone: HeartRateZone?,
    modifier: Modifier = Modifier,
    compactHud: Boolean = false,
    isClimbing: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val zoneList = if (isDark) DarkHrZoneList else LightHrZoneList
    val inactiveColor = if (isDark) HrInactiveCapsule else HrInactiveCapsuleLight
    val activeZoneIndex = zone?.let { z -> zoneList.indexOfFirst { it.first == z }.takeIf { it >= 0 } }
    val activeColor = activeZoneIndex?.let { zoneList[it].second } ?: inactiveColor

    val animatedColor by animateColorAsState(
        targetValue = activeColor,
        animationSpec = tween(durationMillis = 250),
        label = "HrColorAnimation"
    )

    val targetRowWidth = when {
        !compactHud -> 280.dp
        isClimbing -> 128.dp
        else -> 96.dp
    }
    val targetBarHeight = when {
        !compactHud -> 18.dp
        isClimbing -> 12.dp
        else -> 8.dp
    }
    val targetFontSize = when {
        !compactHud -> 50.sp
        isClimbing -> 46.sp
        else -> 34.sp
    }

    val animatedWidth by animateDpAsState(targetValue = targetRowWidth, label = "HrRowWidth")
    val animatedHeight by animateDpAsState(targetValue = targetBarHeight, label = "HrBarHeight")
    val animatedFontSizeSp by animateFloatAsState(targetValue = targetFontSize.value, label = "HrFontSize")

    // Mid-flight liquid stretch + subtle BPM readout pulse on zone transitions
    var previousZone by remember { mutableStateOf<HeartRateZone?>(null) }
    val capsuleStretchX = remember { Animatable(1f) }
    val capsuleStretchY = remember { Animatable(1f) }
    val bpmPulseScale = remember { Animatable(1f) }

    LaunchedEffect(zone) {
        if (previousZone != null && zone != null && previousZone != zone) {
            coroutineScope {
                launch {
                    capsuleStretchX.animateTo(1.22f, spring(dampingRatio = 0.58f, stiffness = 460f))
                    capsuleStretchX.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 360f))
                }
                launch {
                    capsuleStretchY.animateTo(0.86f, spring(dampingRatio = 0.58f, stiffness = 460f))
                    capsuleStretchY.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 360f))
                }
                launch {
                    bpmPulseScale.animateTo(1.07f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                    bpmPulseScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
        previousZone = zone
    }

    val colAlignment = if (compactHud) Alignment.End else Alignment.CenterHorizontally
    val rowArrangement = if (compactHud) Arrangement.End else Arrangement.Center
    val spacing = if (compactHud) 4.dp else 10.dp

    Column(
        modifier = if (compactHud) modifier else modifier.fillMaxWidth(),
        horizontalAlignment = colAlignment
    ) {
        // 4 Capsule Track + Magnetic Sliding Active Capsule
        BoxWithConstraints(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight)
        ) {
            val slotWidth = ((maxWidth - spacing * 3) / 4f).coerceAtLeast(0.dp)
            val cornerRadius = animatedHeight / 2

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(animatedHeight),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(animatedHeight)
                            .clip(RoundedCornerShape(cornerRadius))
                            .background(inactiveColor)
                    )
                }
            }

            if (activeZoneIndex != null) {
                val targetOffsetX = (slotWidth + spacing) * activeZoneIndex
                val animatedOffsetX by animateDpAsState(
                    targetValue = targetOffsetX,
                    animationSpec = spring(dampingRatio = 0.66f, stiffness = 380f),
                    label = "MagneticHrOffset"
                )
                Box(
                    modifier = Modifier
                        .offset(x = animatedOffsetX)
                        .width(slotWidth)
                        .height(animatedHeight)
                        .graphicsLayer {
                            scaleX = capsuleStretchX.value
                            scaleY = capsuleStretchY.value
                        }
                        .clip(RoundedCornerShape(cornerRadius))
                        .background(animatedColor)
                )
            }
        }

        Spacer(modifier = Modifier.height(if (compactHud) 3.dp else 6.dp))

        // BPM Readout with subtle zone-change pulse
        Row(
            modifier = Modifier.graphicsLayer {
                scaleX = bpmPulseScale.value
                scaleY = bpmPulseScale.value
            },
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = rowArrangement
        ) {
            val bpmText = if (heartRateBpm > 0) heartRateBpm.toString() else "--"
            Text(
                text = bpmText,
                color = animatedColor,
                fontSize = animatedFontSizeSp.sp,
                fontFamily = getRobotoFlexFont(width = 75f, weight = 700),
                lineHeight = animatedFontSizeSp.sp,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFeatureSettings = "tnum"
                )
            )

            Spacer(modifier = Modifier.width(3.dp))

            Text(
                text = "bpm",
                color = animatedColor,
                fontSize = if (compactHud) 14.sp else 16.sp,
                fontFamily = getRobotoFlexFont(width = 95f, weight = 500),
                modifier = Modifier.padding(bottom = if (compactHud) 2.dp else 6.dp)
            )
        }
    }
}
