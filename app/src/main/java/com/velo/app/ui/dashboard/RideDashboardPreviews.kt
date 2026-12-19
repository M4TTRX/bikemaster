@file:Suppress("FunctionNaming", "MagicNumber")

package com.velo.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import com.velo.app.ui.theme.VeloTheme

@Preview(name = "Dashboard Idle OLED", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun RideDashboardIdlePreview() {
    VeloTheme(darkTheme = true) {
        RideDashboardScreen(
            telemetry = RideTelemetry.initial(),
            unitSystem = UnitSystem.METRIC,
            rideStatus = RideStatus.IDLE,
            onStartClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onFinishClick = {},
            onResetClick = {}
        )
    }
}

@Preview(name = "Dashboard Recording 2-Digit OLED", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun RideDashboardRecordingTwoDigitPreview() {
    VeloTheme(darkTheme = true) {
        RideDashboardScreen(
            telemetry = RideTelemetry(
                speedKmh = 33.3f,
                maxSpeedKmh = 46.8f,
                avgSpeedKmh = 29.4f,
                heartRateBpm = 148,
                distanceMeters = 24_500.0,
                elapsedTimeSeconds = 3000L,
                cadenceRpm = 92,
                powerWatts = 245,
                avgPowerWatts = 220,
                elevationGainMeters = 410f,
                isGpsActive = true,
                isHeartRateConnected = true,
                isBleCadenceConnected = true,
                isBlePowerConnected = true
            ),
            unitSystem = UnitSystem.METRIC,
            rideStatus = RideStatus.RECORDING,
            onStartClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onFinishClick = {},
            onResetClick = {}
        )
    }
}

@Preview(name = "Dashboard Recording 3-Digit OLED", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun RideDashboardRecordingThreeDigitPreview() {
    VeloTheme(darkTheme = true) {
        RideDashboardScreen(
            telemetry = RideTelemetry(
                speedKmh = 104.2f,
                maxSpeedKmh = 104.2f,
                avgSpeedKmh = 41.0f,
                heartRateBpm = 172,
                distanceMeters = 85_400.0,
                elapsedTimeSeconds = 7200L,
                isGpsActive = true
            ),
            unitSystem = UnitSystem.METRIC,
            rideStatus = RideStatus.RECORDING,
            onStartClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onFinishClick = {},
            onResetClick = {}
        )
    }
}

@Preview(name = "Dashboard Paused OLED", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun RideDashboardPausedPreview() {
    VeloTheme(darkTheme = true) {
        RideDashboardScreen(
            telemetry = RideTelemetry(
                speedKmh = 0.0f,
                maxSpeedKmh = 38.4f,
                avgSpeedKmh = 26.2f,
                heartRateBpm = 112,
                distanceMeters = 12_300.0,
                elapsedTimeSeconds = 1690L,
                isGpsActive = true
            ),
            unitSystem = UnitSystem.METRIC,
            rideStatus = RideStatus.PAUSED,
            onStartClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onFinishClick = {},
            onResetClick = {}
        )
    }
}
