package com.velo.app.data.komoot

import com.velo.app.data.gpx.GpxParser
import com.velo.app.model.gpx.GpxRoute
import kotlinx.serialization.json.Json

object KomootTourParser {
    private const val MIN_COORDINATES_REQUIRED = 2
    private const val MIN_LATITUDE = -90.0
    private const val MAX_LATITUDE = 90.0
    private const val MIN_LONGITUDE = -180.0
    private const val MAX_LONGITUDE = 180.0

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseJson(jsonString: String, tourId: String): GpxRoute {
        val cleanTourId = tourId.trim().removePrefix("tour/").removePrefix("#").trim()
        val dto = json.decodeFromString(KomootTourDto.serializer(), jsonString)
        val items = dto.embedded?.coordinates?.items

        if (items == null || items.size < MIN_COORDINATES_REQUIRED) {
            val count = items?.size ?: 0
            throw IllegalArgumentException(
                "Komoot tour #$cleanTourId contains insufficient coordinates: found $count (minimum 2 required)"
            )
        }

        val rawPoints = items.mapIndexed { index, item ->
            val lat = item.lat
            val lng = item.lng
            val valid = lat != null && lng != null &&
                lat.isFinite() && lng.isFinite() &&
                lat in MIN_LATITUDE..MAX_LATITUDE &&
                lng in MIN_LONGITUDE..MAX_LONGITUDE
            if (!valid) {
                throw IllegalArgumentException(
                    "Komoot tour #$cleanTourId coordinate at index $index is out of bounds or NaN: " +
                        "lat=${item.lat}, lng=${item.lng}"
                )
            }
            GpxParser.RawGpxPoint(
                latitude = lat,
                longitude = lng,
                elevationMeters = item.alt?.takeIf { it.isFinite() }
            )
        }

        val name = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Komoot Tour #$cleanTourId"
        val sanitizedId = cleanTourId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .ifEmpty { "tour" }
        val safeRouteId = "komoot-$sanitizedId"

        return GpxParser.buildRouteFromPoints(
            rawPoints = rawPoints,
            name = name,
            sourceType = "KOMOOT",
            routeId = safeRouteId
        )
    }
}

