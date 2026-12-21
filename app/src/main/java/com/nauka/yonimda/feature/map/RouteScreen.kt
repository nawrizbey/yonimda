package com.nauka.yonimda.feature.map

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.ForkLeft
import androidx.compose.material.icons.outlined.ForkRight
import androidx.compose.material.icons.outlined.LocalTaxi
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.RoundaboutLeft
import androidx.compose.material.icons.outlined.RoundaboutRight
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TurnLeft
import androidx.compose.material.icons.outlined.TurnRight
import androidx.compose.material.icons.outlined.TurnSharpLeft
import androidx.compose.material.icons.outlined.TurnSharpRight
import androidx.compose.material.icons.outlined.TurnSlightLeft
import androidx.compose.material.icons.outlined.TurnSlightRight
import androidx.compose.material.icons.outlined.UTurnLeft
import androidx.compose.material.icons.outlined.UTurnRight
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.ModeOut
import com.nauka.yonimda.data.api.model.RouteMode
import com.nauka.yonimda.data.api.model.RouteOut
import com.nauka.yonimda.data.api.model.StepOut
import com.nauka.yonimda.data.location.URGANCH_CENTER
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.theme.BarlowSemiCondensed
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val LINE_SOURCE = "yon-route-line"
private const val START_SOURCE = "yon-route-start"
private const val END_SOURCE = "yon-route-end"
private const val NAV_USER_SOURCE = "yon-nav-user"
private const val NAV_ARROW_IMAGE = "yon-nav-arrow"

private val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * Yonalish.dc.html — route from the user (or Urganch centre as a demo) to a venue: foot / car
 * routes from our OSRM, step list, and "Boshlash" which switches to in-app navigation mode
 * (live location, follow camera, maneuver banner, rerouting, arrival).
 */
@Composable
fun RouteScreen(venueId: Int, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: RouteViewModel = viewModel(key = "route-$venueId") { RouteViewModel(container, venueId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val deniedText = stringResource(R.string.map_location_denied)

    var deniedCount by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it } || vm.hasLocationPermission()) {
            vm.useMyLocation()
        } else {
            deniedCount++
            vm.permissionDenied()
            if (state.originKind == OriginKind.DEMO) scope.launch { snackbar.showSnackbar(deniedText) }
        }
    }
    LaunchedEffect(Unit) {
        if (vm.needsOrigin()) {
            if (vm.hasLocationPermission()) vm.useMyLocation() else launcher.launch(PERMISSIONS)
        }
    }
    // Back from system settings with the permission granted.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (state.locationProblem == LocationProblem.NEEDS_PERMISSION && vm.hasLocationPermission()) vm.useMyLocation()
    }

    val pins = rememberPinImages()
    val arrow = remember(density) { navArrowBitmap(density.density) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var headerPx by remember { mutableIntStateOf(0) }
    var sheetPx by remember { mutableIntStateOf(0) }
    var rootPx by remember { mutableIntStateOf(0) }
    var bannerPx by remember { mutableIntStateOf(0) }
    var navBarPx by remember { mutableIntStateOf(0) }

    val route = (state.current as? RouteState.Ready)?.route
    val venue = state.venue
    val origin = state.origin
    val nav = state.nav
    val navActive = nav != null
    val navTracking = nav != null && !nav.arrived

    // ---- navigation mode plumbing
    var following by remember { mutableStateOf(true) }
    val navActiveRef = rememberUpdatedState(navActive)
    BackHandler(enabled = navActive) { vm.endNavigation() }
    val view = LocalView.current
    DisposableEffect(view, navActive) {
        if (navActive) view.keepScreenOn = true
        onDispose { if (navActive) view.keepScreenOn = false }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(navTracking, lifecycleOwner) {
        if (navTracking) lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.trackLocation() }
    }

    // Route line + markers (preview).
    LaunchedEffect(style, route, origin, venue, navActive) {
        val s = style ?: return@LaunchedEffect
        if (!s.isFullyLoaded || navActive) return@LaunchedEffect
        val linePoints = route?.geometry?.mapNotNull { p -> if (p.size >= 2) Point.fromLngLat(p[1], p[0]) else null }.orEmpty()
        s.setLine(linePoints)
        s.getSourceAs<GeoJsonSource>(START_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(origin?.let { Feature.fromGeometry(Point.fromLngLat(it.lng, it.lat)) }))
        )
        s.getSourceAs<GeoJsonSource>(NAV_USER_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        s.getSourceAs<GeoJsonSource>(END_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOfNotNull(
                    venue?.let {
                        Feature.fromGeometry(Point.fromLngLat(it.lng, it.lat)).apply {
                            addStringProperty("icon", pinImageName(it.category.icon, selected = true))
                        }
                    }
                )
            )
        )
    }

    // Navigation: remaining part of the route + the user's arrow.
    val navPoints = remember(nav?.route) {
        nav?.route?.geometry?.mapNotNull { p -> if (p.size >= 2) Point.fromLngLat(p[1], p[0]) else null }.orEmpty()
    }
    LaunchedEffect(style, navPoints, nav?.position, nav?.segment, nav?.heading, nav?.offRoute) {
        val s = style ?: return@LaunchedEffect
        val n = nav ?: return@LaunchedEffect
        if (!s.isFullyLoaded) return@LaunchedEffect
        val pos = n.position
        val rest = if (navPoints.size >= 2) navPoints.drop((n.segment + 1).coerceAtMost(navPoints.size - 1)) else navPoints
        val line = if (pos != null && !n.offRoute) listOf(Point.fromLngLat(pos.lng, pos.lat)) + rest else rest
        s.setLine(line)
        s.getSourceAs<GeoJsonSource>(START_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        s.getSourceAs<GeoJsonSource>(END_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOf(
                    Feature.fromGeometry(Point.fromLngLat(n.destination.lng, n.destination.lat)).apply {
                        val icon = if (state.swapped) null else venue?.category?.icon
                        addStringProperty("icon", pinImageName(icon, selected = true))
                    }
                )
            )
        )
        s.getSourceAs<GeoJsonSource>(NAV_USER_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOfNotNull(
                    pos?.let {
                        Feature.fromGeometry(Point.fromLngLat(it.lng, it.lat)).apply {
                            addNumberProperty("bearing", n.heading ?: 0.0)
                        }
                    }
                )
            )
        )
    }

    // Preview: fit camera to route / endpoints, leaving room for the header and the sheet.
    LaunchedEffect(map, route, origin, venue, headerPx, sheetPx, navActive) {
        val m = map ?: return@LaunchedEffect
        if (navActive) return@LaunchedEffect
        val pts = buildList {
            route?.geometry?.forEach { p -> if (p.size >= 2) add(LatLng(p[0], p[1])) }
            origin?.let { add(it.toMap()) }
            venue?.let { add(LatLng(it.lat, it.lng)) }
        }
        if (pts.isEmpty()) return@LaunchedEffect
        // Leaving navigation: drop the follow camera's padding (bounds below reset bearing/tilt).
        val cp = m.cameraPosition
        if (cp.padding?.any { it != 0.0 } == true) {
            runCatching { m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(cp).padding(0.0, 0.0, 0.0, 0.0).build())) }
        }
        val side = with(density) { 48.dp.roundToPx() }
        val extra = with(density) { 40.dp.roundToPx() }
        val distinct = pts.distinctBy { it.latitude to it.longitude }
        val update = if (distinct.size >= 2) {
            CameraUpdateFactory.newLatLngBounds(
                LatLngBounds.Builder().includes(distinct).build(),
                0.0, 0.0,
                side, headerPx + extra, side, sheetPx + with(density) { 16.dp.roundToPx() },
            )
        } else {
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(distinct.first()).zoom(15.0).bearing(0.0).tilt(0.0).build()
            )
        }
        runCatching { m.animateCamera(update, 500) }
    }

    // Navigation: follow the user (zoomed in, tilted, rotated to the direction of travel).
    LaunchedEffect(map, nav?.position, nav?.heading, following, rootPx, bannerPx, navBarPx) {
        val m = map ?: return@LaunchedEffect
        val n = nav ?: return@LaunchedEffect
        val pos = n.position ?: return@LaunchedEffect
        if (!following) return@LaunchedEffect
        val free = (rootPx - bannerPx - navBarPx).coerceAtLeast(0)
        val top = bannerPx + free * 0.35
        val cam = CameraPosition.Builder()
            .target(pos.toMap())
            .zoom(if (n.mode == RouteMode.CAR) 16.5 else 17.0)
            .tilt(45.0)
            .bearing(n.heading ?: m.cameraPosition.bearing)
            .padding(0.0, top, 0.0, navBarPx.toDouble())
            .build()
        runCatching { m.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 900) }
    }

    val fromLabel = when (state.originKind) {
        OriginKind.DEMO -> stringResource(R.string.map_route_from_demo)
        else -> stringResource(R.string.map_route_from_me)
    }
    val venueName = venue?.name ?: "…"
    val mapCd = if (state.swapped) {
        stringResource(R.string.map_route_map_cd, venueName, fromLabel)
    } else {
        stringResource(R.string.map_route_map_cd, fromLabel, venueName)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.MapBackground)
            .onSizeChanged { rootPx = it.height }
    ) {
        MapLibreView(
            initialCamera = remember { cameraAt(URGANCH_CENTER.toMap(), 13.0) },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = mapCd },
            onReady = { m, s ->
                addRouteLayers(s, pins, arrow)
                // The map is heading-up while navigating; the compass would only sit under the status bar.
                m.uiSettings.isCompassEnabled = false
                // Panning during navigation stops following until "Markazlash".
                m.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && navActiveRef.value) {
                        following = false
                    }
                }
                map = m
                style = s
            },
            onDispose = {
                map = null
                style = null
            },
        )

        if (nav == null) {
            RouteHeader(
                fromLabel = fromLabel,
                toLabel = venueName,
                swapped = state.swapped,
                modes = state.modes ?: fallbackModes(),
                selectedMode = state.mode,
                routes = state.routes,
                hasOrigin = origin != null,
                onBack = onBack,
                onSwap = vm::swap,
                onMode = vm::selectMode,
                modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { headerPx = it.height },
            )

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                SnackbarHost(snackbar, Modifier.align(Alignment.CenterHorizontally))
                RouteSheet(
                    state = state,
                    deniedCount = deniedCount,
                    onAllow = {
                        if (deniedCount >= 2) openAppSettings(context) else launcher.launch(PERMISSIONS)
                    },
                    onDemo = vm::useDemoOrigin,
                    onRetryLocation = vm::useMyLocation,
                    onRetryVenue = vm::loadVenue,
                    onRetryRoute = vm::retryRoute,
                    onStart = {
                        if (vm.canNavigate()) {
                            following = true
                            vm.startNavigation(if (state.swapped) fromLabel else venueName)
                        } else if (vm.hasLocationPermission()) {
                            // Demo route: get the real location first; the route reloads from it.
                            vm.useMyLocation()
                        } else if (deniedCount >= 2) {
                            openAppSettings(context)
                        } else {
                            launcher.launch(PERMISSIONS)
                        }
                    },
                    modifier = Modifier.onSizeChanged { sheetPx = it.height },
                )
            }
        } else {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp)
                    .onSizeChanged { bannerPx = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!nav.arrived) NavBanner(nav)
                if (nav.rerouting) ReroutingPill()
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                if (!following && !nav.arrived) {
                    RecenterButton(onClick = { following = true }, modifier = Modifier.padding(end = 16.dp, bottom = 12.dp))
                }
                if (nav.arrived) {
                    ArrivalCard(nav.destinationName, onClose = vm::endNavigation, modifier = Modifier.onSizeChanged { navBarPx = it.height })
                } else {
                    NavBottomBar(nav, onEnd = vm::endNavigation, modifier = Modifier.onSizeChanged { navBarPx = it.height })
                }
            }
        }
    }
}

private fun Style.setLine(points: List<Point>) {
    getSourceAs<GeoJsonSource>(LINE_SOURCE)?.setGeoJson(
        FeatureCollection.fromFeatures(
            if (points.size >= 2) listOf(Feature.fromGeometry(LineString.fromLngLats(points))) else emptyList()
        )
    )
}

private fun addRouteLayers(s: Style, pins: Map<String, android.graphics.Bitmap>, arrow: android.graphics.Bitmap) {
    s.addImages(HashMap(pins))
    s.addImage(NAV_ARROW_IMAGE, arrow)
    s.addSource(GeoJsonSource(LINE_SOURCE))
    s.addSource(GeoJsonSource(START_SOURCE))
    s.addSource(GeoJsonSource(END_SOURCE))
    s.addSource(GeoJsonSource(NAV_USER_SOURCE))
    val primary = YonimdaColors.Primary.toArgb()
    s.addLayer(
        LineLayer("yon-route-casing", LINE_SOURCE).withProperties(
            PropertyFactory.lineColor(Color.White.toArgb()),
            PropertyFactory.lineWidth(11f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    s.addLayer(
        LineLayer("yon-route-line-layer", LINE_SOURCE).withProperties(
            PropertyFactory.lineColor(primary),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    s.addLayer(
        CircleLayer("yon-route-start-halo", START_SOURCE).withProperties(
            PropertyFactory.circleRadius(20f),
            PropertyFactory.circleColor(Color(0x2E1552D9).toArgb()),
        )
    )
    s.addLayer(
        CircleLayer("yon-route-start-dot", START_SOURCE).withProperties(
            PropertyFactory.circleRadius(8f),
            PropertyFactory.circleColor(primary),
            PropertyFactory.circleStrokeColor(Color.White.toArgb()),
            PropertyFactory.circleStrokeWidth(3f),
        )
    )
    s.addLayer(
        CircleLayer("yon-route-end-dot", END_SOURCE).withProperties(
            PropertyFactory.circleRadius(5f),
            PropertyFactory.circleColor(Color.White.toArgb()),
            PropertyFactory.circleStrokeColor(primary),
            PropertyFactory.circleStrokeWidth(3f),
        )
    )
    s.addLayer(
        SymbolLayer("yon-route-end-pin", END_SOURCE).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
    )
    s.addLayer(
        SymbolLayer("yon-nav-user", NAV_USER_SOURCE).withProperties(
            PropertyFactory.iconImage(NAV_ARROW_IMAGE),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
    )
}

@Composable
private fun fallbackModes(): List<ModeOut> = listOf(
    ModeOut(RouteMode.FOOT, stringResource(R.string.map_mode_foot), available = true),
    ModeOut(RouteMode.CAR, stringResource(R.string.map_mode_car), available = true),
    ModeOut("bus", stringResource(R.string.map_mode_bus), available = false),
    ModeOut("taxi", stringResource(R.string.map_mode_taxi), available = false),
)

// ---------------------------------------------------------------- header

@Composable
private fun RouteHeader(
    fromLabel: String,
    toLabel: String,
    swapped: Boolean,
    modes: List<ModeOut>,
    selectedMode: String,
    routes: Map<String, RouteState>,
    hasOrigin: Boolean,
    onBack: () -> Unit,
    onSwap: () -> Unit,
    onMode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(14.dp, shape, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, shape)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.map_route_back),
                    tint = YonimdaColors.Ink,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(YonimdaShape.Large)
                    .background(YonimdaColors.Surface2)
                    .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            ) {
                val me: @Composable () -> Unit = { EndpointRow(label = fromLabel, isVenue = false) }
                val place: @Composable () -> Unit = { EndpointRow(label = toLabel, isVenue = true) }
                if (swapped) place() else me()
                HorizontalDivider(Modifier.padding(start = 36.dp), thickness = 1.dp, color = YonimdaColors.Border)
                if (swapped) me() else place()
            }
            IconButton(onClick = onSwap, enabled = hasOrigin, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.SwapVert,
                    contentDescription = stringResource(R.string.map_route_swap),
                    tint = if (hasOrigin) YonimdaColors.Ink else YonimdaColors.Text3,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { m ->
                val sub = when {
                    !m.available -> m.label ?: stringResource(R.string.map_mode_soon)
                    !hasOrigin -> "—"
                    else -> when (val r = routes[m.mode]) {
                        is RouteState.Ready -> r.route.durationShort.ifEmpty { r.route.durationText }
                        is RouteState.Failed -> "—"
                        else -> "…"
                    }
                }
                ModeChip(
                    label = m.name.ifEmpty { m.mode },
                    sub = sub,
                    icon = modeIcon(m.mode),
                    selected = m.available && m.mode == selectedMode,
                    enabled = m.available,
                    onClick = { onMode(m.mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EndpointRow(label: String, isVenue: Boolean) {
    Row(
        Modifier.height(44.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isVenue) {
            Box(
                Modifier
                    .size(12.dp)
                    .border(1.5.dp, YonimdaColors.Ink, RoundedCornerShape(3.dp))
                    .background(YonimdaColors.Accent, RoundedCornerShape(3.dp))
            )
        } else {
            Box(
                Modifier
                    .size(12.dp)
                    .border(1.5.dp, YonimdaColors.Primary, CircleShape)
                    .padding(1.5.dp)
                    .border(2.dp, Color.White, CircleShape)
                    .background(YonimdaColors.Primary, CircleShape)
            )
        }
        Text(
            label,
            style = YonimdaText.Body.copy(fontWeight = if (isVenue) FontWeight.SemiBold else FontWeight.Medium),
            color = YonimdaColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun modeIcon(mode: String): ImageVector = when (mode) {
    RouteMode.FOOT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    RouteMode.CAR -> Icons.Outlined.DirectionsCar
    "bus" -> Icons.Outlined.DirectionsBus
    "taxi" -> Icons.Outlined.LocalTaxi
    else -> Icons.Outlined.Navigation
}

@Composable
private fun ModeChip(
    label: String,
    sub: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = YonimdaShape.Medium
    val fg = when {
        selected -> Color.White
        enabled -> YonimdaColors.Ink
        else -> YonimdaColors.Text3
    }
    val cd = stringResource(R.string.map_mode_cd, label, sub)
    Column(
        modifier
            .height(64.dp)
            .clip(shape)
            .background(
                when {
                    selected -> YonimdaColors.Primary
                    enabled -> YonimdaColors.Surface2
                    else -> YonimdaColors.Surface
                }
            )
            .then(
                if (enabled) Modifier else Modifier.drawBehind {
                    val w = 1.5.dp.toPx()
                    drawRoundRect(
                        color = YonimdaColors.BorderDisabled,
                        topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                    )
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = cd
                role = Role.Tab
                this.selected = selected
                if (!enabled) disabled()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = YonimdaText.Caption.copy(fontWeight = FontWeight.Bold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp),
        )
        Text(
            sub,
            style = YonimdaText.Caption.copy(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp),
            color = if (selected) Color.White else if (enabled) YonimdaColors.Text2 else YonimdaColors.Text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

// ---------------------------------------------------------------- bottom sheet

@Composable
private fun RouteSheet(
    state: RouteUiState,
    deniedCount: Int,
    onAllow: () -> Unit,
    onDemo: () -> Unit,
    onRetryLocation: () -> Unit,
    onRetryVenue: () -> Unit,
    onRetryRoute: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pane = stringResource(R.string.map_route_details)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(20.dp, YonimdaShape.Sheet, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, YonimdaShape.Sheet)
            .semantics { paneTitle = pane }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(36.dp)
                .height(4.dp)
                .background(YonimdaColors.Handle, RoundedCornerShape(2.dp))
        )
        val current = state.current
        when {
            state.venueError != null -> SheetMessage(
                icon = if (state.venueError == "network") Icons.Outlined.WifiOff else null,
                text = stringResource(if (state.venueError == "network") R.string.map_network_error else R.string.map_route_venue_error),
                primary = stringResource(R.string.map_retry) to onRetryVenue,
            )
            state.locationProblem != null -> {
                val needsPermission = state.locationProblem == LocationProblem.NEEDS_PERMISSION
                SheetMessage(
                    icon = Icons.Outlined.LocationOff,
                    title = stringResource(R.string.map_location_needed_title),
                    text = stringResource(if (needsPermission) R.string.map_location_needed_text else R.string.map_location_off_text),
                    primary = if (needsPermission) {
                        stringResource(if (deniedCount >= 2) R.string.map_location_settings else R.string.map_location_allow) to onAllow
                    } else {
                        stringResource(R.string.map_retry) to onRetryLocation
                    },
                    secondary = stringResource(R.string.map_use_demo) to onDemo,
                )
            }
            state.venueLoading || state.locating || state.origin == null || current == null || current is RouteState.Loading ->
                SheetLoading()
            current is RouteState.Failed -> SheetMessage(
                icon = if (current.code == "network") Icons.Outlined.WifiOff else null,
                text = stringResource(
                    when (current.code) {
                        "no_route" -> R.string.map_route_no_route
                        "route_unavailable" -> R.string.map_route_unavailable
                        "network" -> R.string.map_network_error
                        else -> R.string.map_route_error
                    }
                ),
                primary = stringResource(R.string.map_retry) to onRetryRoute,
            )
            current is RouteState.Ready -> RouteDetails(current.route, onStart, demo = state.originKind == OriginKind.DEMO)
        }
    }
}

@Composable
private fun SheetLoading() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = YonimdaColors.Primary, strokeWidth = 2.dp)
        Text(
            stringResource(R.string.map_route_loading),
            style = YonimdaText.Body,
            color = YonimdaColors.Text2,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun SheetMessage(
    text: String,
    primary: Pair<String, () -> Unit>,
    icon: ImageVector? = null,
    title: String? = null,
    secondary: Pair<String, () -> Unit>? = null,
) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) {
                Box(
                    Modifier.size(32.dp).background(YonimdaColors.PrimarySoft, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp)) }
            }
            Text(
                title ?: text,
                style = if (title != null) YonimdaText.SectionTitle else YonimdaText.RowTitle,
                color = YonimdaColors.Ink,
                modifier = Modifier.weight(1f).semantics { if (title != null) heading() },
            )
        }
        if (title != null) Text(text, style = YonimdaText.Body, color = YonimdaColors.Text2)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(primary.first, primary.second, Modifier.weight(1f))
            if (secondary != null) SecondaryButton(secondary.first, secondary.second, Modifier.weight(1f))
        }
    }
}

@Composable
private fun RouteDetails(route: RouteOut, onStart: () -> Unit, demo: Boolean) {
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            route.durationText,
            style = YonimdaText.VenueTitle.copy(fontSize = 30.sp, lineHeight = 36.sp),
            color = YonimdaColors.Ink,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            route.summaryText.ifEmpty { route.distanceText.orEmpty() },
            style = YonimdaText.Body,
            color = YonimdaColors.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 5.dp),
        )
    }
    val steps = route.steps
    if (steps.isNotEmpty()) {
        LazyColumn(Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 168.dp)) {
            itemsIndexed(steps) { _, step -> StepRow(step) }
        }
    }
    if (demo) {
        Text(
            stringResource(R.string.map_nav_demo_hint),
            style = YonimdaText.Caption,
            color = YonimdaColors.Text2,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
    PrimaryButton(
        text = stringResource(if (demo) R.string.map_nav_use_location else R.string.map_route_start),
        onClick = onStart,
        icon = if (demo) Icons.Outlined.MyLocation else Icons.Outlined.Navigation,
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().height(52.dp),
    )
}

@Composable
private fun StepRow(step: StepOut) {
    Column {
        HorizontalDivider(thickness = 1.dp, color = YonimdaColors.Border2)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 47.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(32.dp).background(YonimdaColors.PrimarySoft, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(maneuverIcon(step.maneuver, step.modifier), null, tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(step.instruction, style = YonimdaText.Label, color = YonimdaColors.Ink)
                if (!step.street.isNullOrBlank()) {
                    Text(step.street, style = YonimdaText.Caption, color = YonimdaColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            step.distanceText?.let {
                Text(it, style = YonimdaText.Distance.copy(fontFamily = BarlowSemiCondensed), color = YonimdaColors.Text2)
            }
        }
    }
}

/** OSRM maneuver type + modifier → icon. */
private fun maneuverIcon(maneuver: String, modifier: String?): ImageVector {
    if (maneuver == "arrive") return Icons.Outlined.Flag
    val m = modifier.orEmpty()
    if (maneuver == "roundabout" || maneuver == "rotary" || maneuver.startsWith("roundabout")) {
        return if (m.contains("left")) Icons.Outlined.RoundaboutLeft else Icons.Outlined.RoundaboutRight
    }
    if (maneuver == "fork") return if (m.contains("left")) Icons.Outlined.ForkLeft else Icons.Outlined.ForkRight
    return when (m) {
        "left" -> Icons.Outlined.TurnLeft
        "right" -> Icons.Outlined.TurnRight
        "slight left" -> Icons.Outlined.TurnSlightLeft
        "slight right" -> Icons.Outlined.TurnSlightRight
        "sharp left" -> Icons.Outlined.TurnSharpLeft
        "sharp right" -> Icons.Outlined.TurnSharpRight
        "uturn" -> Icons.Outlined.UTurnLeft
        else -> Icons.Outlined.ArrowUpward // depart / straight / continue
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

// ---------------------------------------------------------------- navigation mode UI

@Composable
private fun NavBanner(nav: NavState) {
    val steps = nav.route.steps
    val step = steps.getOrNull(nav.stepIndex)
    val next = steps.getOrNull(nav.stepIndex + 1)
    val shape = YonimdaShape.Large
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(14.dp, shape, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .clip(shape)
            .background(YonimdaColors.Primary)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(60.dp).background(Color.White.copy(alpha = 0.16f), YonimdaShape.Medium),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (step != null) maneuverIcon(step.maneuver, step.modifier) else Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    navDistance(nav.toManeuverM),
                    style = YonimdaText.Display.copy(fontSize = 30.sp, lineHeight = 34.sp),
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    step?.instruction?.takeIf { it.isNotBlank() } ?: stringResource(R.string.map_nav_follow_route),
                    style = YonimdaText.CardTitle,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!step?.street.isNullOrBlank()) {
                    Text(
                        step.street,
                        style = YonimdaText.Secondary,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (next != null) {
            Row(
                Modifier.fillMaxWidth().background(YonimdaColors.PrimaryPressed).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(maneuverIcon(next.maneuver, next.modifier), null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.map_nav_then, next.instruction),
                    style = YonimdaText.Secondary.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReroutingPill() {
    Row(
        Modifier
            .shadow(8.dp, CircleShape, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(Modifier.size(14.dp), color = YonimdaColors.Primary, strokeWidth = 2.dp)
        Text(stringResource(R.string.map_nav_rerouting), style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold), color = YonimdaColors.Ink)
    }
}

@Composable
private fun RecenterButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(10.dp, CircleShape, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .clip(CircleShape)
            .background(YonimdaColors.Surface)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Navigation, null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.map_nav_recenter), style = YonimdaText.Button, color = YonimdaColors.Primary)
    }
}

@Composable
private fun NavBottomBar(nav: NavState, onEnd: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val arrival = remember(nav.remainingS.toLong() / 30) {
        android.text.format.DateFormat.getTimeFormat(context)
            .format(java.util.Date(System.currentTimeMillis() + (nav.remainingS * 1000).toLong()))
    }
    Row(
        modifier
            .fillMaxWidth()
            .shadow(20.dp, YonimdaShape.Sheet, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, YonimdaShape.Sheet)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(
                navDuration(nav.remainingS),
                style = YonimdaText.VenueTitle.copy(fontSize = 28.sp, lineHeight = 32.sp),
                color = YonimdaColors.Open,
                maxLines = 1,
            )
            Text(
                navDistance(nav.remainingM) + " · " + stringResource(R.string.map_nav_arrive_at, arrival),
                style = YonimdaText.Secondary,
                color = YonimdaColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PrimaryButton(
            text = stringResource(R.string.map_nav_end),
            onClick = onEnd,
            containerColor = YonimdaColors.Closed,
            modifier = Modifier.height(48.dp),
        )
    }
}

@Composable
private fun ArrivalCard(name: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .shadow(20.dp, YonimdaShape.Sheet, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, YonimdaShape.Sheet)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).background(YonimdaColors.OpenSoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Flag, null, tint = YonimdaColors.Open, modifier = Modifier.size(24.dp)) }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    stringResource(R.string.map_nav_arrived),
                    style = YonimdaText.SectionTitle,
                    color = YonimdaColors.Ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(name, style = YonimdaText.Body, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        PrimaryButton(
            text = stringResource(R.string.map_nav_close),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        )
    }
}

/** "120 m" / "1,2 km". */
@Composable
private fun navDistance(m: Double): String {
    val v = m.coerceAtLeast(0.0)
    return when {
        v < 50 -> stringResource(R.string.map_nav_m, (Math.round(v / 5) * 5).toInt())
        v < 1000 -> stringResource(R.string.map_nav_m, (Math.round(v / 10) * 10).toInt())
        else -> stringResource(R.string.map_nav_km, String.format(java.util.Locale.getDefault(), "%.1f", v / 1000))
    }
}

/** "12 daq" / "1 soat 5 daq". */
@Composable
private fun navDuration(seconds: Double): String {
    val mins = kotlin.math.ceil(seconds.coerceAtLeast(0.0) / 60).toInt().coerceAtLeast(1)
    return if (mins < 60) {
        stringResource(R.string.map_nav_min, mins)
    } else {
        stringResource(R.string.map_nav_h_min, mins / 60, mins % 60)
    }
}

/** The user's marker while navigating: white disc with a blue direction arrow (points north). */
private fun navArrowBitmap(density: Float): android.graphics.Bitmap {
    val size = (44 * density).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val cx = size / 2f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    paint.setShadowLayer(3f * density, 0f, 1f * density, Color(0x660F1B2D).toArgb())
    c.drawCircle(cx, cx, 17f * density, paint)
    paint.clearShadowLayer()
    paint.color = YonimdaColors.Primary.toArgb()
    c.drawCircle(cx, cx, 14f * density, paint)
    paint.color = android.graphics.Color.WHITE
    val d = density
    val path = android.graphics.Path().apply {
        moveTo(cx, cx - 8f * d)
        lineTo(cx + 6.5f * d, cx + 7f * d)
        lineTo(cx, cx + 3.5f * d)
        lineTo(cx - 6.5f * d, cx + 7f * d)
        close()
    }
    c.drawPath(path, paint)
    return bmp
}
