@file:Suppress("FunctionNaming", "MagicNumber")

package com.velo.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyRationaleDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                PrivacyRationaleHeader()

                Spacer(modifier = Modifier.height(12.dp))

                PrivacyRationaleBody()

                Spacer(modifier = Modifier.height(20.dp))

                PrivacyRationaleConfirmButton(onDismiss = {
                    view.performAppClickHaptic()
                    onDismiss()
                })
            }
        }
    }
}

@Composable
private fun PrivacyRationaleHeader() {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = "Privacy",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp)
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    Text(
        text = "Privacy & Permissions",
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 20.sp,
        fontFamily = getRobotoFlexFont(width = 90f, weight = 700),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun PrivacyRationaleBody() {
    Text(
        text = "BikeMaster processes your ride telemetry on-device with no user account, " +
            "no ads, and no analytics tracking.",
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(12.dp))

    PrivacyItem(
        title = "Location & Elevation",
        body = "Used only during active rides to record speed, distance, elevation, and your GPX track."
    )
    PrivacyItem(
        title = "Bluetooth & Wear OS",
        body = "Used to connect paired cycling sensors and stream heart rate from your watch companion."
    )
    PrivacyItem(
        title = "Health Connect",
        body = "Writes workout sessions, routes, speed, distance, cadence, heart rate, power, " +
            "and elevation only when you enable sync and approve permissions."
    )
    PrivacyItem(
        title = "Network Requests",
        body = "Map tiles are fetched from OpenFreeMap while viewing the map. " +
            "Komoot is queried only when you import a Komoot route link."
    )
}

@Composable
private fun PrivacyRationaleConfirmButton(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = MaterialTheme.colorScheme.onPrimary),
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Got it",
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 16.sp,
            fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
        )
    }
}

@Composable
private fun PrivacyItem(
    title: String,
    body: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 19.sp
        )
    }
}
