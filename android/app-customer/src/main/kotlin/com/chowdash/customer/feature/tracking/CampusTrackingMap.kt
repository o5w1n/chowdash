package com.chowdash.customer.feature.tracking

import android.content.Context
import android.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.customer.R
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.concurrent.atomic.AtomicBoolean

const val ACADEMIC_CITY_LAT = 5.6919
const val ACADEMIC_CITY_LNG = -0.2070
private const val DEFAULT_CAMPUS_ZOOM = 16.0
private const val OSM_USER_AGENT = "ChowDash-Android/1.0"

private const val ROUTE_LINE_SOURCE_ID = "route-line-source"
private const val ROUTE_LINE_LAYER_ID = "route-line-layer"
private const val VENDOR_SOURCE_ID = "chowdash-vendor-source"
private const val VENDOR_LAYER_ID = "chowdash-vendor-layer"
private const val DESTINATION_SOURCE_ID = "chowdash-destination-source"
private const val DESTINATION_LAYER_ID = "chowdash-destination-layer"
private const val RIDER_HALO_LAYER_ID = "chowdash-rider-halo-layer"
private const val RIDER_SOURCE_ID = "chowdash-rider-source"
private const val RIDER_LAYER_ID = "chowdash-rider-layer"

data class MapPoint(
    val lat: Double,
    val lng: Double,
)

private object MapLibreSetup {
    private val initialized = AtomicBoolean(false)

    fun ensureInitialized(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            val appContext = context.applicationContext
            MapLibre.getInstance(appContext)
            val okHttpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("User-Agent", OSM_USER_AGENT)
                        .build()
                    chain.proceed(request)
                }
                .build()
            HttpRequestUtil.setOkHttpClient(okHttpClient)
        }
    }
}

@Composable
fun CampusTrackingMap(
    vendorCoordinate: MapPoint?,
    destinationCoordinate: MapPoint?,
    riderCoordinate: MapPoint?,
    fulfillmentMode: FulfillmentMode,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val styleJson = remember(context) {
        context.resources.openRawResource(R.raw.osm_style).bufferedReader().use { it.readText() }
    }

    val mapView = remember(context) {
        MapLibreSetup.ensureInitialized(context)
        MapView(context).apply {
            onCreate(null)
        }
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        var isStarted = false
        var isResumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (!isStarted) {
                        mapView.onStart()
                        isStarted = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!isStarted) {
                        mapView.onStart()
                        isStarted = true
                    }
                    if (!isResumed) {
                        mapView.onResume()
                        isResumed = true
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (isResumed) {
                        mapView.onPause()
                        isResumed = false
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (isResumed) {
                        mapView.onPause()
                        isResumed = false
                    }
                    if (isStarted) {
                        mapView.onStop()
                        isStarted = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (isResumed) {
                mapView.onPause()
                isResumed = false
            }
            if (isStarted) {
                mapView.onStop()
                isStarted = false
            }
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView, styleJson) {
        mapView.getMapAsync { map ->
            mapLibreMap = map
            map.uiSettings.isCompassEnabled = false
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            map.uiSettings.isAttributionEnabled = false
            map.uiSettings.isLogoEnabled = false

            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(ACADEMIC_CITY_LAT, ACADEMIC_CITY_LNG))
                .zoom(DEFAULT_CAMPUS_ZOOM)
                .build()

            map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                setupMarkerLayers(style)
                loadedStyle = style
            }
        }
    }

    val effectiveDestination = if (fulfillmentMode == FulfillmentMode.PICKUP) {
        null
    } else {
        destinationCoordinate
    }

    LaunchedEffect(
        mapLibreMap,
        loadedStyle,
        vendorCoordinate,
        effectiveDestination,
        riderCoordinate,
        fulfillmentMode,
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val style = loadedStyle ?: return@LaunchedEffect

        updateSourcePoint(style, VENDOR_SOURCE_ID, vendorCoordinate)
        updateSourcePoint(style, DESTINATION_SOURCE_ID, effectiveDestination)
        updateSourcePoint(style, RIDER_SOURCE_ID, riderCoordinate)
        updateRouteLine(
            style = style,
            points = buildRoutePoints(
                vendorCoordinate = vendorCoordinate,
                riderCoordinate = riderCoordinate,
                destinationCoordinate = destinationCoordinate,
                fulfillmentMode = fulfillmentMode,
            ),
        )

        updateCamera(
            map = map,
            points = listOfNotNull(vendorCoordinate, effectiveDestination, riderCoordinate),
        )
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        MapLegendBar(
            showDestination = effectiveDestination != null,
            showRider = riderCoordinate != null,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        )

        Surface(
            shape = ChowDashShapeTokens.Pill,
            color = ChowDashColors.CardSurface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        ) {
            Text(
                text = "© OpenStreetMap",
                style = MaterialTheme.typography.labelSmall,
                color = ChowDashColors.MutedInk,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

private fun setupMarkerLayers(style: Style) {
    if (style.getSource(ROUTE_LINE_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(ROUTE_LINE_SOURCE_ID, emptyFeatureCollection()))
        style.addLayer(
            LineLayer(ROUTE_LINE_LAYER_ID, ROUTE_LINE_SOURCE_ID).withProperties(
                lineColor(Color.parseColor("#D95F28")),
                lineWidth(4f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    if (style.getSource(VENDOR_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(VENDOR_SOURCE_ID, emptyFeatureCollection()))
        style.addLayer(
            CircleLayer(VENDOR_LAYER_ID, VENDOR_SOURCE_ID).withProperties(
                circleRadius(8f),
                circleColor(Color.parseColor("#D95F28")),
                circleStrokeWidth(2.5f),
                circleStrokeColor(Color.WHITE),
            ),
        )
    }

    if (style.getSource(DESTINATION_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(DESTINATION_SOURCE_ID, emptyFeatureCollection()))
        style.addLayer(
            CircleLayer(DESTINATION_LAYER_ID, DESTINATION_SOURCE_ID).withProperties(
                circleRadius(8f),
                circleColor(Color.parseColor("#2E7D32")),
                circleStrokeWidth(2.5f),
                circleStrokeColor(Color.WHITE),
            ),
        )
    }

    if (style.getSource(RIDER_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(RIDER_SOURCE_ID, emptyFeatureCollection()))
        style.addLayer(
            CircleLayer(RIDER_HALO_LAYER_ID, RIDER_SOURCE_ID).withProperties(
                circleRadius(14f),
                circleColor(Color.parseColor("#40D95F28")),
            ),
        )
        style.addLayer(
            CircleLayer(RIDER_LAYER_ID, RIDER_SOURCE_ID).withProperties(
                circleRadius(7f),
                circleColor(Color.parseColor("#1F1712")),
                circleStrokeWidth(2.5f),
                circleStrokeColor(Color.WHITE),
            ),
        )
    }
}

private fun updateSourcePoint(style: Style, sourceId: String, point: MapPoint?) {
    val source = style.getSourceAs<GeoJsonSource>(sourceId) ?: return
    if (point == null) {
        source.setGeoJson(emptyFeatureCollection())
    } else {
        val feature = Feature.fromGeometry(Point.fromLngLat(point.lng, point.lat))
        source.setGeoJson(FeatureCollection.fromFeature(feature))
    }
}

private fun updateRouteLine(style: Style, points: List<MapPoint>) {
    val source = style.getSourceAs<GeoJsonSource>(ROUTE_LINE_SOURCE_ID) ?: return
    source.setGeoJson(buildRouteFeatureCollection(points))
}

internal fun buildRoutePoints(
    vendorCoordinate: MapPoint?,
    riderCoordinate: MapPoint?,
    destinationCoordinate: MapPoint?,
    fulfillmentMode: FulfillmentMode,
): List<MapPoint> {
    val effectiveDestination = if (fulfillmentMode == FulfillmentMode.PICKUP) {
        null
    } else {
        destinationCoordinate
    }
    return listOfNotNull(vendorCoordinate, riderCoordinate, effectiveDestination)
}

internal fun buildRouteFeatureCollection(points: List<MapPoint>): FeatureCollection {
    if (points.size < 2) {
        return emptyFeatureCollection()
    }
    val lngLats = points.map { Point.fromLngLat(it.lng, it.lat) }
    val feature = Feature.fromGeometry(LineString.fromLngLats(lngLats))
    return FeatureCollection.fromFeature(feature)
}

private fun emptyFeatureCollection(): FeatureCollection =
    FeatureCollection.fromFeatures(emptyArray())

private fun updateCamera(map: MapLibreMap, points: List<MapPoint>) {
    when {
        points.isEmpty() -> {
            map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(ACADEMIC_CITY_LAT, ACADEMIC_CITY_LNG),
                    DEFAULT_CAMPUS_ZOOM,
                ),
            )
        }
        points.size == 1 -> {
            val single = points.first()
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(single.lat, single.lng),
                    DEFAULT_CAMPUS_ZOOM,
                ),
            )
        }
        else -> {
            val distinct = points.distinctBy { "${it.lat},${it.lng}" }
            if (distinct.size == 1) {
                val single = distinct.first()
                map.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(single.lat, single.lng),
                        DEFAULT_CAMPUS_ZOOM,
                    ),
                )
            } else {
                val boundsBuilder = LatLngBounds.Builder()
                distinct.forEach { boundsBuilder.include(LatLng(it.lat, it.lng)) }
                map.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 96),
                )
            }
        }
    }
}

@Composable
private fun MapLegendBar(
    showDestination: Boolean,
    showRider: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = ChowDashShapeTokens.Pill,
        color = ChowDashColors.CardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(label = "Store", color = ChowDashColors.EmberPrimary)
            if (showDestination) {
                LegendDot(label = "Drop-off", color = ChowDashColors.SuccessGreen)
            }
            if (showRider) {
                LegendDot(label = "Rider", color = ChowDashColors.EspressoInk)
            }
        }
    }
}

@Composable
private fun LegendDot(
    label: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = ChowDashColors.EspressoInk,
        )
    }
}
