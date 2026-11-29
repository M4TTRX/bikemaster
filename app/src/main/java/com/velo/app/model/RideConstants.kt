package com.velo.app.model

/**
 * Standard default wheel circumference in millimeters (700 x 25c road wheel).
 */
const val DEFAULT_WHEEL_CIRCUMFERENCE_MM = 2105

const val METERS_PER_KM = 1000.0
const val KM_TO_MILES = 0.621371
const val KM_TO_MILES_F = 0.621371f
const val METERS_TO_FEET = 3.28084f

fun metersToDisplayDistance(meters: Double, unitSystem: UnitSystem): Double {
    val km = meters / METERS_PER_KM
    return if (unitSystem == UnitSystem.METRIC) km else km * KM_TO_MILES
}

fun kmhToDisplaySpeed(kmh: Float, unitSystem: UnitSystem): Float =
    if (unitSystem == UnitSystem.METRIC) kmh else kmh * KM_TO_MILES_F

fun metersToDisplayElevation(meters: Float, unitSystem: UnitSystem): Float =
    if (unitSystem == UnitSystem.METRIC) meters else meters * METERS_TO_FEET
