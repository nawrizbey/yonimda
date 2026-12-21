package com.nauka.yonimda.feature.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.AfishaItem
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.ui.components.CategoryTile
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.PhotoPlaceholder
import com.nauka.yonimda.ui.components.SearchFieldButton
import com.nauka.yonimda.ui.components.SectionHeader
import com.nauka.yonimda.ui.components.TimePill
import com.nauka.yonimda.ui.components.VenueCardItem
import com.nauka.yonimda.ui.components.YonimdaHeader
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText

/** Bosh sahifa (design/Main.dc.html). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSearch: () -> Unit,
    onCategory: (String) -> Unit,
    onVenue: (Int) -> Unit,
    onMap: () -> Unit,
    onAfisha: (Int) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(darkIcons = false)

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result -> if (result.values.any { it }) vm.onLocationGranted() }
    val requestLocation = {
        permissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        )
    }
    LaunchedEffect(Unit) {
        if (!container.location.hasPermission() && !HomeViewModel.permissionAsked) {
            HomeViewModel.permissionAsked = true
            requestLocation()
        }
    }

    val content = state.content
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { vm.load(refresh = true) },
        modifier = Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2),
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            item(key = "header") {
                HomeHeader(
                    cityName = content?.cityName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.home_city_default),
                    cities = state.cities.map { it.slug to it.name },
                    onOpenCities = vm::loadCities,
                    onSelectCity = vm::selectCity,
                    onSearch = onSearch,
                )
            }
            when {
                content == null && state.loading -> item(key = "loading") {
                    LoadingState(Modifier.height(320.dp))
                }
                content == null -> item(key = "error") {
                    ErrorState(
                        message = apiErrorText(state.error),
                        onRetry = { vm.load() },
                        isNetwork = state.error == "network",
                        modifier = Modifier.height(380.dp),
                    )
                }
                else -> {
                    if (content.categories.isNotEmpty()) {
                        item(key = "categories") {
                            CategoryGrid(content.categories, onCategory)
                        }
                    }
                    if (content.afisha.isNotEmpty()) {
                        item(key = "afisha_title") {
                            val cinema = content.categories.firstOrNull { it.kind == "cinema" }
                                ?: content.categories.firstOrNull { it.kind == "theatre" }
                            SectionHeader(
                                title = stringResource(R.string.home_afisha_title),
                                action = if (cinema != null) stringResource(R.string.home_afisha_link) else null,
                                onAction = { cinema?.let { onCategory(it.slug) } },
                            )
                        }
                        item(key = "afisha") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(content.afisha, key = { it.sessionId }) { a ->
                                    AfishaCard(a, onClick = { onAfisha(a.venueId) })
                                }
                            }
                        }
                    }
                    item(key = "nearby_title") {
                        SectionHeader(
                            title = stringResource(R.string.home_nearby_title),
                            action = stringResource(R.string.home_nearby_map),
                            onAction = onMap,
                        )
                    }
                    if (!state.hasLocation) {
                        item(key = "location_hint") {
                            LocationHint(onAllow = requestLocation)
                        }
                    }
                    if (content.nearby.isEmpty()) {
                        item(key = "nearby_empty") {
                            EmptyState(
                                icon = Icons.Outlined.Place,
                                title = stringResource(R.string.home_nearby_empty),
                                modifier = Modifier.height(240.dp),
                            )
                        }
                    }
                    items(content.nearby, key = { "v${it.id}" }) { card ->
                        VenueCardItem(
                            card = card,
                            onClick = { onVenue(card.id) },
                            onToggleFavorite = if (state.loggedIn) ({ vm.toggleFavorite(card.id) }) else null,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    cityName: String,
    cities: List<Pair<String, String>>,
    onOpenCities: () -> Unit,
    onSelectCity: (String) -> Unit,
    onSearch: () -> Unit,
) {
    YonimdaHeader(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val logoCd = stringResource(R.string.home_logo_cd)
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.logo_wordmark_white),
                    contentDescription = logoCd,
                    modifier = Modifier.height(40.dp),
                )
            }
            CityButton(cityName, cities, onOpenCities, onSelectCity)
        }
        Text(
            stringResource(R.string.home_title),
            style = YonimdaText.Display,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 6.dp)
                .semantics { heading() },
        )
        Spacer(Modifier.height(14.dp))
        SearchFieldButton(placeholder = stringResource(R.string.home_search_hint), onClick = onSearch)
    }
}

@Composable
private fun CityButton(
    cityName: String,
    cities: List<Pair<String, String>>,
    onOpen: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val cd = stringResource(R.string.home_city_cd, cityName)
    Box {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(YonimdaShape.Small)
                .clickable(role = Role.Button) { onOpen(); expanded = true }
                .semantics(mergeDescendants = true) { contentDescription = cd }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Outlined.Place, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(cityName, style = YonimdaText.Button, color = Color.White, maxLines = 1)
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded && cities.isNotEmpty(), onDismissRequest = { expanded = false }) {
            cities.forEach { (slug, name) ->
                DropdownMenuItem(
                    text = { Text(name, style = YonimdaText.Label) },
                    onClick = { expanded = false; onSelect(slug) },
                )
            }
        }
    }
}


@Composable
private fun CategoryGrid(categories: List<CategoryCount>, onCategory: (String) -> Unit) {
    Column(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        categories.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    CategoryTile(
                        label = c.name,
                        icon = categoryIcon(c.icon.ifBlank { c.slug }),
                        onClick = { onCategory(c.slug) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AfishaCard(item: AfishaItem, onClick: () -> Unit) {
    Row(
        Modifier
            .width(236.dp)
            .height(84.dp)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val posterShape = RoundedCornerShape(8.dp)
        NetworkImage(
            url = item.posterUrl,
            contentDescription = stringResource(R.string.home_poster_cd),
            modifier = Modifier.size(width = 50.dp, height = 66.dp),
            shape = posterShape,
            placeholder = { PhotoPlaceholder(Modifier.fillMaxSize(), shape = posterShape, iconSize = 20.dp) },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.time.isNotBlank()) TimePill(item.time)
                Text(
                    item.kindLabel,
                    style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold),
                    color = YonimdaColors.Text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(item.title, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.venueName, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LocationHint(onAllow: () -> Unit) {
    Row(
        Modifier
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            .fillMaxWidth()
            .clip(YonimdaShape.Medium)
            .background(YonimdaColors.PrimarySoft)
            .clickable(role = Role.Button, onClick = onAllow)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.MyLocation, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp))
        Text(
            stringResource(R.string.home_location_hint),
            style = YonimdaText.Secondary,
            color = YonimdaColors.Ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.home_location_allow),
            style = YonimdaText.Label.copy(fontSize = 14.sp),
            color = YonimdaColors.Primary,
        )
    }
}
