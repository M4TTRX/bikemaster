@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming")

package com.velo.app.ui.rides

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.CompletedRide
import com.velo.app.model.RideExportFormat
import com.velo.app.model.UnitSystem
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.viewmodel.PastRideShareState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RideShareBottomSheet(
    shareState: PastRideShareState,
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    onSyncHealthConnect: (CompletedRide) -> Unit
) {
    if (shareState is PastRideShareState.Closed) return

    val context = LocalContext.current
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetContainer = MaterialTheme.colorScheme.surfaceContainer
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetContainer,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            when (shareState) {
                is PastRideShareState.Closed -> Unit
                is PastRideShareState.Preparing -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContainedLoadingIndicator()
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = "Preparing ride export...",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontFamily = getRobotoFlexFont(width = 92f, weight = 650)
                        )
                    }
                }
                is PastRideShareState.Ready -> {
                    val ride = shareState.payload.ride
                    val shareFile = shareState.payload.shareFile
                    val formatLabel = when (shareFile.format) {
                        RideExportFormat.GPX -> "GPX 1.1 • GPS, Power, HR & Cadence"
                        RideExportFormat.TCX -> "TCX • Indoor Telemetry & Zones"
                    }

                    Text(
                        text = "Share Ride",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 24.sp,
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 800)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${ride.title} • $formatLabel",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        ShareActionRow(
                            presentation = ShareActionPresentation(
                                icon = Icons.Default.Share,
                                title = "Share Activity File (.${shareFile.format.name.lowercase()})",
                                subtitle = "Android share sheet with ${shareFile.fileName} and ride stats",
                                shape = RoundedCornerShape(
                                    topStart = 24.dp,
                                    topEnd = 24.dp,
                                    bottomStart = 8.dp,
                                    bottomEnd = 8.dp
                                ),
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            onClick = {
                                view.performAppClickHaptic()
                                RideShareLauncher.shareActivityFile(
                                    context = context,
                                    shareFile = shareFile,
                                    ride = ride,
                                    unitSystem = unitSystem
                                )
                                onDismiss()
                            }
                        )

                        ShareActionRow(
                            presentation = ShareActionPresentation(
                                icon = if (shareState.healthConnectStatusMessage != null &&
                                    !shareState.isHealthConnectError
                                ) {
                                    Icons.Default.Check
                                } else {
                                    Icons.Default.CloudUpload
                                },
                                title = "Sync to Strava via Health Connect",
                                subtitle = shareState.healthConnectStatusMessage
                                    ?: "Uploads workout & GPS route to Health Connect for Strava auto-import",
                                shape = RoundedCornerShape(8.dp),
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = if (shareState.isHealthConnectError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            ),
                            isBusy = shareState.isSyncingHealthConnect,
                            onClick = {
                                if (!shareState.isSyncingHealthConnect) {
                                    view.performAppClickHaptic()
                                    onSyncHealthConnect(ride)
                                }
                            }
                        )

                        ShareActionRow(
                            presentation = ShareActionPresentation(
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                title = "Upload on Strava Web",
                                subtitle = "Saves ${shareFile.fileName} to Downloads and opens strava.com/upload",
                                shape = RoundedCornerShape(
                                    topStart = 8.dp,
                                    topEnd = 8.dp,
                                    bottomStart = 24.dp,
                                    bottomEnd = 24.dp
                                ),
                                iconContainerColor = if (isDark) Color(0xFF3E2212) else Color(0xFFFFEDE4),
                                iconTint = Color(0xFFFC4C02)
                            ),
                            onClick = {
                                view.performAppClickHaptic()
                                RideShareLauncher.saveToDownloadsAndOpenStravaWeb(
                                    context = context,
                                    shareFile = shareFile
                                )
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class ShareActionPresentation(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val shape: RoundedCornerShape,
    val iconContainerColor: Color,
    val iconTint: Color
)

@Composable
private fun ShareActionRow(
    presentation: ShareActionPresentation,
    isBusy: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(presentation.shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = MaterialTheme.colorScheme.primary),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(presentation.iconContainerColor),
            contentAlignment = Alignment.Center
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = presentation.iconTint
                )
            } else {
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = null,
                    tint = presentation.iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = presentation.title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 17.sp,
                fontFamily = getRobotoFlexFont(width = 92f, weight = 700)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = presentation.subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}
