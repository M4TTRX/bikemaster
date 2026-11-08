package com.velo.app.data.komoot

import androidx.annotation.Keep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Keep
data class KomootTourRef(
    val tourId: String,
    val shareToken: String? = null
)

@Keep
@Serializable
data class KomootTourDto(
    val id: Long? = null,
    val name: String? = null,
    val distance: Double? = null,
    val duration: Double? = null,
    @SerialName("elevation_up") val elevationUp: Double? = null,
    @SerialName("elevation_down") val elevationDown: Double? = null,
    @SerialName("_embedded") val embedded: KomootEmbeddedDto? = null
)

@Keep
@Serializable
data class KomootEmbeddedDto(
    val coordinates: KomootCoordinatesDto? = null
)

@Keep
@Serializable
data class KomootCoordinatesDto(
    val items: List<KomootCoordinateItemDto> = emptyList()
)

@Keep
@Serializable
data class KomootCoordinateItemDto(
    val lat: Double? = null,
    val lng: Double? = null,
    val alt: Double? = null,
    val t: Long? = null
)
