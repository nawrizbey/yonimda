package com.nauka.yonimda.feature.category

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.components.CategoryChip
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.HeaderActionButton
import com.nauka.yonimda.ui.components.InfoNote
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.VenueCardItem
import com.nauka.yonimda.ui.components.VenueCardSubtitle
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.flow.distinctUntilChanged

/** Toifa roʻyxati (design/Toifa, Restoran, Teatr, Kinoteatr, Oquv, Kongilochar .dc.html). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(slug: String, onBack: () -> Unit, onVenue: (Int) -> Unit, onMap: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: CategoryViewModel = viewModel(key = "category_$slug") { CategoryViewModel(container, slug) }
    val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(darkIcons = false)

    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2),
    ) {
        YonimdaTopBar(
            title = state.header?.title.orEmpty(),
            subtitle = state.header?.subtitle,
            onBack = onBack,
            actions = {
                HeaderActionButton(
                    icon = Icons.Outlined.Map,
                    contentDescription = stringResource(R.string.category_map_cd),
                    onClick = onMap,
                )
            },
        )
        FilterRow(
            kind = state.kind,
            filters = state.filters,
            onChange = vm::setFilters,
            modifier = Modifier.padding(top = 12.dp),
        )

        val listState = rememberLazyListState()
        // Infinite scroll: request the next page when one of the last 4 rows becomes visible.
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
            }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) vm.loadMore() }
        }
        // A short first page may not fill the screen: keep loading while the end is visible.
        LaunchedEffect(state.items.size, state.canLoadMore) {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (state.canLoadMore && last >= info.totalItemsCount - 4) vm.loadMore()
        }
        LaunchedEffect(state.filters) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }

        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { vm.reload(refresh = true) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loading -> LoadingState()
                state.error != null && !state.loaded -> ErrorState(
                    message = apiErrorText(state.error),
                    onRetry = { vm.reload() },
                    isNetwork = state.error == "network",
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val hint = state.header?.hint
                    if (!hint.isNullOrBlank()) {
                        item(key = "hint") { InfoNote(hint, Modifier.fillMaxWidth()) }
                    }
                    if (state.items.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                icon = categoryIcon(slug),
                                title = stringResource(R.string.category_empty),
                                actionLabel = if (!state.filters.isDefault) stringResource(R.string.category_reset) else null,
                                onAction = vm::resetFilters,
                                modifier = Modifier.height(360.dp),
                            )
                        }
                    }
                    items(state.items, key = { it.id }) { card ->
                        VenueCardItem(
                            card = card,
                            onClick = { onVenue(card.id) },
                            showThumbnail = false,
                            subtitle = VenueCardSubtitle.Address,
                        )
                    }
                    pagingFooter(state.loadingMore, state.loadMoreFailed, vm::retryLoadMore)
                }
            }
        }
    }
}

/** Spinner while the next page loads, or a "retry" row when it failed. */
internal fun LazyListScope.pagingFooter(loadingMore: Boolean, failed: Boolean, onRetry: () -> Unit) {
    if (loadingMore) {
        item(key = "paging_more") {
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = YonimdaColors.Primary, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            }
        }
    }
    if (failed) {
        item(key = "paging_error") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onRetry),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.category_load_more_error), style = YonimdaText.Label, color = YonimdaColors.Primary)
            }
        }
    }
}

private val EDUCATION_SECTIONS = listOf(
    "Tillar" to R.string.category_section_languages,
    "IT" to R.string.category_section_it,
    "Aniq fanlar" to R.string.category_section_exact,
)

/** Sort dropdown + filter chips; which chips appear depends on the category kind (see the designs). */
@Composable
private fun FilterRow(
    kind: String?,
    filters: CategoryFilters,
    onChange: ((CategoryFilters) -> CategoryFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
    data class Chip(val key: String, val label: Int, val selected: Boolean, val check: Boolean = false, val change: (CategoryFilters) -> CategoryFilters)

    val open = Chip("open", R.string.category_open_now, filters.openNow, check = true) { it.copy(openNow = !it.openNow) }
    val discount = Chip("discount", R.string.category_discount, filters.discount) { it.copy(discount = !it.discount) }
    val within1km = Chip("1km", R.string.category_within_1km, filters.within1km) { it.copy(within1km = !it.within1km) }
    val sortFirst = kind != CategoryKind.THEATRE
    val chips: List<Chip> = when (kind) {
        CategoryKind.THEATRE -> listOf(
            Chip("today", R.string.category_today, filters.day == "today") { it.copy(day = if (it.day == "today") null else "today") },
            Chip("tomorrow", R.string.category_tomorrow, filters.day == "tomorrow") {
                it.copy(day = if (it.day == "tomorrow") null else "tomorrow")
            },
            discount,
            Chip("kids", R.string.category_kids, filters.kids) { it.copy(kids = !it.kids) },
        )
        CategoryKind.EDUCATION -> EDUCATION_SECTIONS.map { (name, res) ->
            Chip("sec_$name", res, filters.section == name) { it.copy(section = if (it.section == name) null else name) }
        } + open
        CategoryKind.GENERAL -> listOf(
            open,
            discount,
            Chip("free", R.string.category_free, filters.free) { it.copy(free = !it.free) },
            within1km,
        )
        else -> listOf(open, discount, within1km)
    }

    val filtersCd = stringResource(R.string.category_filters_cd)
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = filtersCd },
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sortFirst) item(key = "sort") { SortChip(filters.sort) { s -> onChange { it.copy(sort = s) } } }
        items(chips, key = { it.key }) { c ->
            CategoryChip(
                text = stringResource(c.label),
                selected = c.selected,
                onClick = { onChange(c.change) },
                showCheckWhenSelected = c.check,
            )
        }
        if (!sortFirst) item(key = "sort") { SortChip(filters.sort) { s -> onChange { it.copy(sort = s) } } }
    }
}

@Composable
private fun SortChip(sort: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(
        SortKey.DISTANCE to R.string.category_sort_distance,
        SortKey.PRICE to R.string.category_sort_price,
        SortKey.RATING to R.string.category_sort_rating,
    )
    val label = options.firstOrNull { it.first == sort }?.second ?: R.string.category_sort_distance
    Box {
        CategoryChip(
            text = stringResource(label),
            selected = sort != SortKey.DISTANCE,
            onClick = { expanded = true },
            leadingIcon = Icons.Rounded.SwapVert,
            trailingIcon = Icons.Rounded.KeyboardArrowDown,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = YonimdaShape.Medium,
            containerColor = YonimdaColors.Surface,
        ) {
            options.forEach { (key, res) ->
                DropdownMenuItem(
                    text = { Text(stringResource(res), style = YonimdaText.Label, color = YonimdaColors.Ink) },
                    trailingIcon = if (key == sort) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = YonimdaColors.Primary) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}
