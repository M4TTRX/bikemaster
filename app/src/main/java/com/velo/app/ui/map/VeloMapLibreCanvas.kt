@file:Suppress(
    "MagicNumber",
    "LongMethod",
    "CyclomaticComplexMethod",
    "FunctionNaming",
    "LongParameterList"
)

package com.velo.app.ui.map

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.RouteNavigationState
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource

private const val STYLE_ASSET_URI = "asset://map_style_oled.json"
private const val SOURCE_RIDDEN = "source-gpx-ridden"
private const val LAYER_RIDDEN = "layer-gpx-ridden"
private const val SOURCE_UPCOMING = "source-gpx-upcoming"
private const val LAYER_UPCOMING = "layer-gpx-upcoming"
private const val SOURCE_TETHER = "source-gpx-tether"
private const val LAYER_TETHER = "layer-gpx-tether"
private const val SOURCE_ARRIVAL = "source-gpx-arrival"
private const val LAYER_ARRIVAL_HALO = "layer-gpx-arrival-halo"
private const val LAYER_ARRIVAL_CORE = "layer-gpx-arrival-core"
private const val SOURCE_PUCK = "source-rider-puck"
private const val LAYER_PUCK_HALO = "layer-rider-puck-halo"
private const val LAYER_PUCK_DISC = "layer-rider-puck-disc"

@Composable
fun VeloMapLibreCanvas(
    modifier: Modifier = Modifier,
    route: GpxRoute? = null,
    navigationState: RouteNavigationState? = null,
    riderLatitude: Double? = null,
    riderLongitude: Double? = null,
    bearingDegrees: Float = 0.0f,
    isOverviewMode: Boolean = false,
    showVignettes: Boolean = true
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember { createConfiguredMapView(context) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var isStyleLoaded by remember { mutableStateOf(false) }
    var lastCameraLat by remember { mutableStateOf<Double?>(null) }
    var lastCameraLon by remember { mutableStateOf<Double?>(null) }
    var lastCameraBearing by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    val matchedTrackIndex = navigationState?.matchedTrackIndex ?: 0
    val isOffCourse = navigationState?.isOffCourse == true
    val nearestTrackLat = navigationState?.nearestTrackLatitude
    val nearestTrackLon = navigationState?.nearestTrackLongitude

    LaunchedEffect(mapLibreMap, isStyleLoaded, route) {
        val style = mapLibreMap?.style?.takeIf { isStyleLoaded && it.isFullyLoaded } ?: return@LaunchedEffect
        val arrivalGeoJson = if (route != null) {
            GpxGeoJsonBuilder.buildArrivalPointGeoJson(route)
        } else {
            GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION
        }
        (style.getSource(SOURCE_ARRIVAL) as? GeoJsonSource)?.setGeoJson(arrivalGeoJson)
    }

    LaunchedEffect(mapLibreMap, isStyleLoaded, route, matchedTrackIndex) {
        val style = mapLibreMap?.style?.takeIf { isStyleLoaded && it.isFullyLoaded } ?: return@LaunchedEffect
        val riddenGeoJson = if (route != null && matchedTrackIndex > 0) {
            GpxGeoJsonBuilder.buildRiddenTrackGeoJson(route.points, matchedTrackIndex)
        } else {
            GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION
        }
        (style.getSource(SOURCE_RIDDEN) as? GeoJsonSource)?.setGeoJson(riddenGeoJson)

        val upcomingGeoJson = if (route != null) {
            GpxGeoJsonBuilder.buildUpcomingTrackGeoJson(route, matchedTrackIndex)
        } else {
            GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION
        }
        (style.getSource(SOURCE_UPCOMING) as? GeoJsonSource)?.setGeoJson(upcomingGeoJson)
    }

    LaunchedEffect(
        mapLibreMap,
        isStyleLoaded,
        isOffCourse,
        nearestTrackLat,
        nearestTrackLon,
        riderLatitude,
        riderLongitude
    ) {
        val style = mapLibreMap?.style?.takeIf { isStyleLoaded && it.isFullyLoaded } ?: return@LaunchedEffect
        val hasOffCourseTether = isOffCourse &&
            riderLatitude != null &&
            riderLongitude != null
        val tetherGeoJson = if (hasOffCourseTether && nearestTrackLat != null && nearestTrackLon != null) {
            GpxGeoJsonBuilder.buildOffCourseTetherGeoJson(
                riderLat = riderLatitude,
                riderLon = riderLongitude,
                targetLat = nearestTrackLat,
                targetLon = nearestTrackLon
            )
        } else {
            GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION
        }
        (style.getSource(SOURCE_TETHER) as? GeoJsonSource)?.setGeoJson(tetherGeoJson)
    }

    LaunchedEffect(mapLibreMap, isStyleLoaded, riderLatitude, riderLongitude, bearingDegrees) {
        val style = mapLibreMap?.style?.takeIf { isStyleLoaded && it.isFullyLoaded } ?: return@LaunchedEffect
        val puckGeoJson = if (riderLatitude != null && riderLongitude != null) {
            GpxGeoJsonBuilder.buildRiderPuckGeoJson(riderLatitude, riderLongitude, bearingDegrees)
        } else {
            GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION
        }
        (style.getSource(SOURCE_PUCK) as? GeoJsonSource)?.setGeoJson(puckGeoJson)
    }

    LaunchedEffect(mapLibreMap, isStyleLoaded, isOverviewMode, route, riderLatitude, riderLongitude, bearingDegrees) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!isStyleLoaded) return@LaunchedEffect
        if (isOverviewMode && route != null && route.points.isNotEmpty()) {
            val boundsBuilder = LatLngBounds.Builder()
            route.points.forEach { pt ->
                boundsBuilder.include(LatLng(pt.latitude, pt.longitude))
            }
            try {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120))
            } catch (e: IllegalArgumentException) {
                android.util.Log.w("VeloMapLibreCanvas", "Failed to fit route bounds", e)
            }
        } else if (!isOverviewMode) {
            val target = if (riderLatitude != null && riderLongitude != null) {
                LatLng(riderLatitude, riderLongitude)
            } else if (route != null && route.points.isNotEmpty()) {
                LatLng(route.points.first().latitude, route.points.first().longitude)
            } else {
                null
            }
            if (target != null && shouldUpdateCamera(
                    target = target,
                    bearing = bearingDegrees,
                    lastLat = lastCameraLat,
                    lastLon = lastCameraLon,
                    lastBearing = lastCameraBearing
                )
            ) {
                lastCameraLat = target.latitude
                lastCameraLon = target.longitude
                lastCameraBearing = bearingDegrees
                val camPos = CameraPosition.Builder()
                    .target(target)
                    .zoom(if (riderLatitude != null) 16.0 else 14.5)
                    .bearing(bearingDegrees.toDouble())
                    .tilt(if (riderLatitude != null) 30.0 else 0.0)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(camPos), 400)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = {
                mapView.apply {
                    getMapAsync { map ->
                        mapLibreMap = map
                        map.setStyle(Style.Builder().fromUri(STYLE_ASSET_URI)) { loadedStyle ->
                            initMapLayers(loadedStyle)
                            isStyleLoaded = true
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (showVignettes) {
            // Top pitch-black gradient legibility vignette
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black, Color.Transparent)
                        )
                    )
            )

            // Bottom pitch-black gradient legibility vignette
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black)
                        )
                    )
            )
        }
    }
}

private fun createConfiguredMapView(context: Context): MapView {
    org.maplibre.android.MapLibre.getInstance(context.applicationContext)
    return MapView(context).apply {
        getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = false
            }
        }
    }
}

private fun initMapLayers(style: Style) {
    // 1. Ridden track line
    val riddenSource = GeoJsonSource(SOURCE_RIDDEN)
    style.addSource(riddenSource)
    style.addLayer(
        LineLayer(LAYER_RIDDEN, SOURCE_RIDDEN).apply {
            setProperties(
                lineColor(GpxGeoJsonBuilder.COLOR_RIDDEN),
                lineWidth(4.5f),
                lineDasharray(arrayOf(3f, 3f)),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
    )

    // 2. Upcoming track line
    val upcomingSource = GeoJsonSource(SOURCE_UPCOMING)
    style.addSource(upcomingSource)
    style.addLayer(
        LineLayer(LAYER_UPCOMING, SOURCE_UPCOMING).apply {
            setProperties(
                lineColor(get("color")),
                lineWidth(6.5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        }
    )

    // 3. Off-course tether line
    val tetherSource = GeoJsonSource(SOURCE_TETHER)
    style.addSource(tetherSource)
    style.addLayer(
        LineLayer(LAYER_TETHER, SOURCE_TETHER).apply {
            setProperties(
                lineColor(GpxGeoJsonBuilder.COLOR_OFF_COURSE_TETHER),
                lineWidth(3.5f),
                lineDasharray(arrayOf(2f, 2f))
            )
        }
    )

    // 4. Arrival destination marker
    val arrivalSource = GeoJsonSource(SOURCE_ARRIVAL)
    style.addSource(arrivalSource)
    style.addLayer(
        CircleLayer(LAYER_ARRIVAL_HALO, SOURCE_ARRIVAL).apply {
            setProperties(
                circleRadius(14f),
                circleColor(GpxGeoJsonBuilder.COLOR_ARRIVAL),
                circleOpacity(0.35f)
            )
        }
    )
    style.addLayer(
        CircleLayer(LAYER_ARRIVAL_CORE, SOURCE_ARRIVAL).apply {
            setProperties(
                circleRadius(7f),
                circleColor(GpxGeoJsonBuilder.COLOR_ARRIVAL),
                circleStrokeWidth(2.5f),
                circleStrokeColor("#FFFFFF")
            )
        }
    )

    // 5. Oversized Rider location puck
    val puckSource = GeoJsonSource(SOURCE_PUCK)
    style.addSource(puckSource)
    style.addLayer(
        CircleLayer(LAYER_PUCK_HALO, SOURCE_PUCK).apply {
            setProperties(
                circleRadius(24f),
                circleColor(GpxGeoJsonBuilder.COLOR_ARRIVAL),
                circleOpacity(0.25f)
            )
        }
    )
    style.addLayer(
        CircleLayer(LAYER_PUCK_DISC, SOURCE_PUCK).apply {
            setProperties(
                circleRadius(12f),
                circleColor("#FFFFFF"),
                circleStrokeWidth(3f),
                circleStrokeColor(GpxGeoJsonBuilder.COLOR_ARRIVAL)
            )
        }
    )
}

private fun shouldUpdateCamera(
    target: LatLng,
    bearing: Float,
    lastLat: Double?,
    lastLon: Double?,
    lastBearing: Float?
): Boolean {
    if (lastLat == null || lastLon == null || lastBearing == null) return true
    val distanceMeters = target.distanceTo(LatLng(lastLat, lastLon))
    val bearingDiff = kotlin.math.abs(bearing - lastBearing).let { diff ->
        if (diff > 180f) 360f - diff else diff
    }
    return distanceMeters >= 2.0 || bearingDiff >= 5.0f
}
