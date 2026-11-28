@file:Suppress(
    "MagicNumber",
    "LongMethod",
    "FunctionNaming",
    "CyclomaticComplexMethod"
)

package com.velo.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.HeartRateZone
import com.velo.app.ui.theme.HrInactiveCapsule
import com.velo.app.ui.theme.HrZone1Warmup
import com.velo.app.ui.theme.HrZone2Aerobic
import com.velo.app.ui.theme.HrZone3Cardio
import com.velo.app.ui.theme.HrZone4Peak
import com.velo.app.ui.theme.getRobotoFlexFont

private val HrZoneList = listOf(
    HeartRateZone.WARMUP to HrZone1Warmup,
    HeartRateZone.AEROBIC to HrZone2Aerobic,
    HeartRateZone.CARDIO to HrZone3Cardio,
    HeartRateZone.PEAK to HrZone4Peak
)

@Composable
fun HeartRateZoneCapsules(
    heartRateBpm: Int,
    zone: HeartRateZone?,
    modifier: Modifier = Modifier,
    compactHud: Boolean = false,
    isClimbing: Boolean = false
) {
    val activeColor = when (zone) {
        HeartRateZone.WARMUP -> HrZone1Warmup
        HeartRateZone.AEROBIC -> HrZone2Aerobic
        HeartRateZone.CARDIO -> HrZone3Cardio
        HeartRateZone.PEAK -> HrZone4Peak
        null -> HrInactiveCapsule
    }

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

    val colAlignment = if (compactHud) Alignment.End else Alignment.CenterHorizontally
    val rowArrangement = if (compactHud) Arrangement.End else Arrangement.Center

    Column(
        modifier = if (compactHud) modifier else modifier.fillMaxWidth(),
        horizontalAlignment = colAlignment
    ) {
        // 4 Horizontal Thick Capsules
        Row(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight),
            horizontalArrangement = Arrangement.spacedBy(if (compactHud) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HrZoneList.forEach { (z, targetColor) ->
                val isCurrentZone = zone == z
                val capsuleColor = if (isCurrentZone) targetColor else HrInactiveCapsule

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(animatedHeight)
                        .clip(RoundedCornerShape(animatedHeight / 2))
                        .background(capsuleColor)
                )
            }
        }

        Spacer(modifier = Modifier.height(if (compactHud) 3.dp else 6.dp))

        // BPM Readout
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = rowArrangement
        ) {
            val bpmText = if (heartRateBpm > 0) heartRateBpm.toString() else "--"
            Text(
                text = bpmText,
                color = animatedColor,
                fontSize = animatedFontSizeSp.sp,
                fontFamily = getRobotoFlexFont(width = 75f, weight = 700),
                lineHeight = animatedFontSizeSp.sp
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
