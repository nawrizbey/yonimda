package com.nauka.yonimda.feature.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nauka.yonimda.data.location.LatLng as AppLatLng
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.YonimdaColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import kotlin.math.sqrt

/** Self-hosted vector style: Uzbekistan PMTiles + sprites + glyphs served by our nginx (see docs/ANDROID.md, docs/MAP_TILES.md). */
internal const val MAP_STYLE_URL = "https://4aral.uz/yonimda/tiles/style.json?v=2"
internal const val DEFAULT_ZOOM = 14.0

internal fun AppLatLng.toMap() = LatLng(lat, lng)

/**
 * A MapLibre [MapView] inside Compose. Creates the view once, forwards the lifecycle of the
 * current [LocalLifecycleOwner], loads [MAP_STYLE_URL] and calls [onReady] once the style is
 * loaded. [onDispose] receives the last camera position before the view is destroyed (to restore
 * it when the screen comes back).
 */
@Composable
internal fun MapLibreView(
    initialCamera: CameraPosition,
    onReady: (MapLibreMap, Style) -> Unit,
    modifier: Modifier = Modifier,
    onDispose: (CameraPosition?) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnDispose by rememberUpdatedState(onDispose)

    val holder = remember {
        MapLibre.getInstance(context.applicationContext)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .camera(initialCamera)
            .textureMode(true)
            .compassEnabled(true)
            .logoEnabled(false)
            // Our own ⓘ (MapAttributionButton) replaces MapLibre's attribution button and dialog.
            .attributionEnabled(false)
        val view = MapView(context, options)
        view.onCreate(null)
        val h = MapHolder(view)
        view.getMapAsync { map ->
            h.map = map
            map.uiSettings.setTiltGesturesEnabled(false)
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isAttributionEnabled = false
            map.setStyle(Style.Builder().fromUri(MAP_STYLE_URL)) { style ->
                if (!h.destroyed) currentOnReady(map, style)
            }
        }
        h
    }

    DisposableEffect(lifecycle, holder) {
        val view = holder.view
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!started) { view.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> if (!resumed) { view.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> if (resumed) { view.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> if (started) { view.onStop(); started = false }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            currentOnDispose(holder.map?.cameraPosition)
            holder.destroyed = true
            if (resumed) view.onPause()
            if (started) view.onStop()
            view.onDestroy()
        }
    }

    Box(modifier) {
        AndroidView(factory = { holder.view }, modifier = Modifier.fillMaxSize())
        MapAttributionButton(Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 4.dp))
    }
}

/**
 * Small ⓘ in the map's bottom-left corner. Opens our own "About the map" dialog: where the map runs
 * and the OpenStreetMap / OpenMapTiles attribution that the ODbL licence requires.
 */
@Composable
private fun MapAttributionButton(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    Box(
        modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = stringResource(R.string.map_about_title),
                tint = YonimdaColors.Text2,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.map_about_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.map_about_server), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.map_about_osm), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.map_about_names), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.map_about_report),
                        style = MaterialTheme.typography.bodySmall,
                        color = YonimdaColors.Text2,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.map_about_close)) } },
            dismissButton = {
                TextButton(onClick = { uriHandler.openUri("https://www.openstreetmap.org/copyright") }) {
                    Text(stringResource(R.string.map_about_license))
                }
            },
        )
    }
}

private class MapHolder(val view: MapView) {
    var map: MapLibreMap? = null
    var destroyed = false
}

internal fun cameraAt(target: LatLng, zoom: Double = DEFAULT_ZOOM): CameraPosition =
    CameraPosition.Builder().target(target).zoom(zoom).build()

/** Shows the blue "you are here" dot. No-op without location permission. */
@SuppressLint("MissingPermission")
internal fun MapLibreMap.showUserDot(context: Context, style: Style, hasPermission: Boolean) {
    val lc = locationComponent
    try {
        if (!hasPermission) {
            if (lc.isLocationComponentActivated) lc.setLocationComponentEnabled(false)
            return
        }
        if (!lc.isLocationComponentActivated) {
            lc.activateLocationComponent(
                LocationComponentActivationOptions.builder(context, style)
                    .useDefaultLocationEngine(true)
                    .build()
            )
        }
        lc.setLocationComponentEnabled(true)
        lc.setCameraMode(CameraMode.NONE)
        lc.setRenderMode(RenderMode.NORMAL)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
        // style not ready / component misuse: the dot is optional
    }
}

// ---------------------------------------------------------------- marker images

/** Backend category icon names that get their own marker image; anything else uses "place". */
internal val PIN_ICON_KEYS = listOf("restaurant", "local_cafe", "theater_comedy", "movie", "school", "sports_esports", "place")

internal fun pinKey(icon: String?): String = icon?.takeIf { it in PIN_ICON_KEYS } ?: "place"

internal fun pinImageName(icon: String?, selected: Boolean): String =
    "yon-pin-${pinKey(icon)}" + if (selected) "-sel" else ""

/**
 * Marker bitmaps like the designs: a 36dp blue rounded square with a white category icon and
 * a diamond tail; the selected one is a 48dp yellow square with an ink icon.
 * Keys are [pinImageName] values. Add them to a [Style] with `style.addImages(HashMap(it))`.
 */
@Composable
internal fun rememberPinImages(): Map<String, Bitmap> {
    val density = LocalDensity.current
    val painters = PIN_ICON_KEYS.map { rememberVectorPainter(categoryIcon(it)) }
    return remember(density) {
        buildMap {
            PIN_ICON_KEYS.forEachIndexed { i, key ->
                put(pinImageName(key, false), drawPin(painters[i], density, selected = false))
                put(pinImageName(key, true), drawPin(painters[i], density, selected = true))
            }
        }
    }
}

private fun drawPin(painter: VectorPainter, density: Density, selected: Boolean): Bitmap = with(density) {
    val box = (if (selected) 48f else 36f) * this.density
    val radius = (if (selected) 14f else 10f) * this.density
    val tail = (if (selected) 14f else 10f) * this.density
    val overlap = (if (selected) 8f else 6f) * this.density
    val icon = (if (selected) 26f else 20f) * this.density
    val pad = 4f * this.density
    val half = tail * sqrt(2f) / 2f
    val tailCy = box - overlap + tail / 2f
    val tipY = tailCy + half
    val w = (box + pad * 2).toInt()
    val h = (pad + tipY + 1f * this.density).toInt()
    val fill = if (selected) YonimdaColors.Accent else YonimdaColors.Primary
    val iconColor = if (selected) YonimdaColors.Ink else Color.White

    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val left = pad
    val top = pad
    val cx = left + box / 2f
    val shape = Path().apply {
        addRoundRect(RectF(left, top, left + box, top + box), radius, radius, Path.Direction.CW)
        val d = Path().apply {
            moveTo(cx, top + tailCy - half)
            lineTo(cx + half, top + tailCy)
            lineTo(cx, top + tailCy + half)
            lineTo(cx - half, top + tailCy)
            close()
        }
        op(d, Path.Op.UNION)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fill.toArgb()
        setShadowLayer(3f * this@with.density, 0f, 1.5f * this@with.density, Color(0x660F1B2D).toArgb())
    }
    canvas.drawPath(shape, paint)

    val composeCanvas = androidx.compose.ui.graphics.Canvas(canvas)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, composeCanvas, Size(w.toFloat(), h.toFloat())) {
        translate(left = cx - icon / 2f, top = top + (box - icon) / 2f) {
            with(painter) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(iconColor)) }
        }
    }
    bmp
}
