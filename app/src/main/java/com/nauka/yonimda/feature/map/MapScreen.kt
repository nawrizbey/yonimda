package com.nauka.yonimda.feature.map

import android.Manifest
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.data.location.URGANCH_CENTER
import com.nauka.yonimda.ui.components.DemoPill
import com.nauka.yonimda.ui.components.DistanceTile
import com.nauka.yonimda.ui.components.OpenStatusText
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.RatingRow
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.bearingDegrees
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.max

private const val VENUES_SOURCE = "yon-venues"
private const val VENUES_LAYER = "yon-venues-layer"

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/** Xarita.dc.html — full-screen map with category filters and a venue preview card. */
@Composable
fun MapScreen(onVenue: (Int) -> Unit, onSearch: () -> Unit, onRoute: (Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: MapViewModel = viewModel { MapViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current

    val pins = rememberPinImages()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var hasPermission by remember { mutableStateOf(vm.hasLocationPermission()) }
    val snackbar = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.any { it } || vm.hasLocationPermission()
        hasPermission = granted
        vm.locate(granted)
    }

    val deniedText = stringResource(R.string.map_location_denied)
    val unknownText = stringResource(R.string.map_location_unknown)
    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            snackbar.showSnackbar(if (msg == MapMessage.LOCATION_DENIED) deniedText else unknownText)
        }
    }

    // Camera moves requested by the VM ("my location").
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        vm.cameraRequests.collect { p ->
            val zoom = max(m.cameraPosition.zoom, DEFAULT_ZOOM)
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(p.toMap(), zoom), 600)
        }
    }

    // Markers.
    LaunchedEffect(style, state.venues, state.selectedId) {
        val s = style ?: return@LaunchedEffect
        if (!s.isFullyLoaded) return@LaunchedEffect
        val features = state.venues.map { v ->
            val sel = v.id == state.selectedId
            Feature.fromGeometry(Point.fromLngLat(v.lng, v.lat)).apply {
                addNumberProperty("id", v.id)
                addStringProperty("icon", pinImageName(v.category.icon, sel))
                addNumberProperty("z", if (sel) 1 else 0)
            }
        }
        s.getSourceAs<GeoJsonSource>(VENUES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    // Blue dot.
    LaunchedEffect(map, style, hasPermission) {
        val m = map ?: return@LaunchedEffect
        val s = style ?: return@LaunchedEffect
        m.showUserDot(context, s, hasPermission)
    }

    BackHandler(enabled = state.selectedId != null) { vm.select(null) }

    val onSelect by rememberUpdatedState<(Int?) -> Unit> { vm.select(it) }
    val tapSlopPx = with(density) { 12.dp.toPx() }
    val initialCamera = remember {
        vm.savedCamera ?: cameraAt((state.userLocation ?: URGANCH_CENTER).toMap())
    }

    Box(Modifier.fillMaxSize().background(YonimdaColors.MapBackground)) {
        MapLibreView(
            initialCamera = initialCamera,
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = context.getString(R.string.map_venues_cd, state.venues.size) },
            onReady = { m, s ->
                s.addImages(HashMap(pins))
                s.addSource(GeoJsonSource(VENUES_SOURCE))
                s.addLayer(
                    SymbolLayer(VENUES_LAYER, VENUES_SOURCE).withProperties(
                        PropertyFactory.iconImage(Expression.get("icon")),
                        PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.symbolSortKey(Expression.get("z")),
                    )
                )
                m.uiSettings.setCompassMargins(0, with(density) { 170.dp.roundToPx() }, with(density) { 16.dp.roundToPx() }, 0)
                m.addOnMapClickListener { latLng ->
                    val pt = m.projection.toScreenLocation(latLng)
                    val hits = m.queryRenderedFeatures(
                        RectF(pt.x - tapSlopPx, pt.y - tapSlopPx, pt.x + tapSlopPx, pt.y + tapSlopPx),
                        VENUES_LAYER,
                    )
                    val hit = hits.maxByOrNull { it.getNumberProperty("z")?.toInt() ?: 0 }
                    onSelect(hit?.getNumberProperty("id")?.toInt())
                    true
                }
                map = m
                style = s
            },
            onDispose = { camera ->
                vm.savedCamera = camera
                map = null
                style = null
            },
        )

        // ---- top: search pill + category chips + status
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp)
        ) {
            SearchPill(onClick = onSearch, modifier = Modifier.padding(horizontal = 16.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                item(key = "all") {
                    MapChip(
                        text = stringResource(R.string.map_filter_all),
                        icon = null,
                        selected = state.category == null,
                        onClick = { vm.selectCategory(null) },
                    )
                }
                items(state.categories, key = { it.slug }) { c ->
                    MapChip(
                        text = c.name,
                        icon = categoryIcon(c.icon.ifEmpty { c.slug }),
                        selected = state.category == c.slug,
                        onClick = { vm.selectCategory(c.slug) },
                    )
                }
            }
            MapStatus(
                loading = state.loading,
                error = state.error,
                empty = !state.loading && state.error == null && state.venues.isEmpty(),
                onRetry = vm::retry,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            )
        }

        // ---- bottom: snackbar, my-location button, preview card
        val selected = state.selected
        var lastSelected by remember { mutableStateOf<VenueCard?>(null) }
        if (selected != null) lastSelected = selected
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            SnackbarHost(snackbar, Modifier.align(Alignment.CenterHorizontally))
            LocateButton(
                locating = state.locating,
                onClick = {
                    if (vm.hasLocationPermission()) {
                        hasPermission = true
                        vm.locate(true)
                    } else {
                        permissionLauncher.launch(LOCATION_PERMISSIONS)
                    }
                },
                modifier = Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 16.dp),
            )
            AnimatedVisibility(
                visible = selected != null,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                lastSelected?.let { v ->
                    VenuePreviewCard(
                        venue = v,
                        user = state.userLocation,
                        onRoute = { onRoute(v.id) },
                        onDetails = { onVenue(v.id) },
                        onDismiss = { vm.select(null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cd = stringResource(R.string.map_search_cd)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .shadow(8.dp, YonimdaShape.Large, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .clickable(role = Role.Button, onClickLabel = cd, onClick = onClick)
            .semantics { contentDescription = cd }
            .padding(start = 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.map_search_hint),
            style = YonimdaText.Input,
            color = YonimdaColors.Text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Outlined.Search, contentDescription = null, tint = YonimdaColors.Text3, modifier = Modifier.size(20.dp))
    }
}

/** Floating 44dp filter chip over the map (white with shadow / primary when selected). */
@Composable
private fun MapChip(text: String, icon: ImageVector?, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .shadow(4.dp, YonimdaShape.Medium, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
                .clip(YonimdaShape.Medium)
                .background(if (selected) YonimdaColors.Primary else YonimdaColors.Surface)
                .semantics { this.selected = selected }
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(horizontal = if (selected && icon == null) 16.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    icon, contentDescription = null,
                    tint = if (selected) Color.White else YonimdaColors.Primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text,
                style = YonimdaText.Label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                color = if (selected) Color.White else YonimdaColors.Ink,
                maxLines = 1,
            )
        }
    }
}

/** Small floating pill under the chips: loading / error + retry / empty. */
@Composable
private fun MapStatus(loading: Boolean, error: String?, empty: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (!loading && error == null && !empty) return
    Surface(
        modifier = modifier.shadow(4.dp, RoundedCornerShape(20.dp), ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow),
        shape = RoundedCornerShape(20.dp),
        color = YonimdaColors.Surface,
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = if (error != null) 4.dp else 14.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                loading -> {
                    CircularProgressIndicator(Modifier.size(16.dp), color = YonimdaColors.Primary, strokeWidth = 2.dp)
                    Text(stringResource(R.string.ui_loading), style = YonimdaText.Caption, color = YonimdaColors.Text2)
                }
                error != null -> {
                    if (error == "network") {
                        Icon(Icons.Outlined.WifiOff, null, tint = YonimdaColors.Closed, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        stringResource(if (error == "network") R.string.map_network_error else R.string.map_load_error),
                        style = YonimdaText.Caption,
                        color = YonimdaColors.Ink,
                    )
                    Text(
                        stringResource(R.string.map_retry),
                        style = YonimdaText.Label,
                        color = YonimdaColors.Primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button, onClick = onRetry)
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 10.dp),
                    )
                }
                else -> Text(stringResource(R.string.map_empty), style = YonimdaText.Caption, color = YonimdaColors.Text2)
            }
        }
    }
}

@Composable
private fun LocateButton(locating: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .shadow(8.dp, YonimdaShape.Large, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow),
        shape = YonimdaShape.Large,
        color = YonimdaColors.Surface,
        contentColor = YonimdaColors.Primary,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (locating) {
                CircularProgressIndicator(Modifier.size(22.dp), color = YonimdaColors.Primary, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.MyLocation, contentDescription = stringResource(R.string.map_my_location), modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun VenuePreviewCard(
    venue: VenueCard,
    user: LatLng?,
    onRoute: () -> Unit,
    onDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    var dragged by remember { mutableStateOf(0f) }
    val dismissPx = with(density) { 48.dp.toPx() }
    val paneTitle = stringResource(R.string.map_selected_venue)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(20.dp, YonimdaShape.Sheet, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow)
            .background(YonimdaColors.Surface, YonimdaShape.Sheet)
            .semantics { this.paneTitle = paneTitle }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { dragged += it },
                onDragStarted = { dragged = 0f },
                onDragStopped = { if (dragged > dismissPx) onDismiss() },
            )
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(36.dp)
                .height(4.dp)
                .background(YonimdaColors.Handle, RoundedCornerShape(2.dp))
        )
        Row(
            Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
                .clip(YonimdaShape.Medium)
                .clickable(role = Role.Button, onClick = onDetails),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(60.dp).background(YonimdaColors.Accent, YonimdaShape.Medium),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    categoryIcon(venue.category.icon.ifEmpty { venue.category.slug }),
                    contentDescription = null,
                    tint = YonimdaColors.Ink,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    venue.name,
                    style = YonimdaText.CardTitle.copy(fontSize = 19.sp, lineHeight = 22.sp),
                    color = YonimdaColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RatingRow(
                        rating = venue.rating,
                        ratingCount = venue.ratingCount,
                        text = if (venue.ratingCount > 0) {
                            stringResource(R.string.map_rating_line, venue.ratingCount, venue.category.name)
                        } else {
                            venue.category.name
                        },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (venue.isDemo) DemoPill()
                }
                OpenStatusText(isOpen = venue.open?.isOpen, label = venue.open?.label, text = venue.open?.text)
                if (!venue.address.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Outlined.Flag, null, tint = YonimdaColors.Primary, modifier = Modifier.size(14.dp))
                        Text(
                            venue.address,
                            style = YonimdaText.Secondary,
                            color = YonimdaColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            venue.distanceText?.let { d ->
                DistanceTile(
                    distanceText = d,
                    bearingDegrees = user?.let { bearingDegrees(it.lat, it.lng, venue.lat, venue.lng) },
                )
            }
        }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(
                text = stringResource(R.string.map_directions),
                onClick = onRoute,
                icon = Icons.Outlined.Navigation,
                modifier = Modifier.weight(1.4f),
            )
            SecondaryButton(
                text = stringResource(R.string.map_details),
                onClick = onDetails,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
