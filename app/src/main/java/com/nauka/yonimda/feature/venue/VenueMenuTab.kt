package com.nauka.yonimda.feature.venue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.MenuItemOut
import com.nauka.yonimda.data.api.model.MenuOut
import com.nauka.yonimda.ui.components.DiscountBadge
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.StalePriceLabel
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.launch

/** Items before the first section in the list: chips (sticky) + updated line. */
private const val MENU_HEADER_ITEMS = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MenuTab(vm: VenueViewModel, contentPadding: PaddingValues) {
    val state by vm.menu.collectAsStateWithLifecycle()
    when (val s = state) {
        null, Load.Loading -> TabLoading()
        is Load.Error -> TabError(s.code, vm::loadMenu)
        is Load.Content -> PullToRefreshBox(isRefreshing = false, onRefresh = vm::loadMenu) {
            MenuContent(s.data, contentPadding)
        }
    }
}

@Composable
private fun MenuContent(menu: MenuOut, contentPadding: PaddingValues) {
    val sections = menu.sections.filter { it.items.isNotEmpty() }
    if (sections.isEmpty()) {
        EmptyState(Icons.Outlined.RestaurantMenu, stringResource(R.string.venue_menu_empty), subtitle = menu.updatedText)
        return
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentSection by remember(sections) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            if (!listState.canScrollForward && first > 0) sections.lastIndex
            else (first - MENU_HEADER_ITEMS + 1).coerceIn(0, sections.lastIndex)
        }
    }
    val currency = menu.currencyText.ifBlank { stringResource(R.string.venue_currency) }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
        stickyHeader(key = "chips") {
            StickyChips(
                labels = sections.map { it.name },
                selected = currentSection,
                onSelect = { i -> scope.launch { listState.animateScrollToItem(i + MENU_HEADER_ITEMS) } },
            )
        }
        item(key = "updated") { UpdatedLine(menu.updatedText) }
        sections.forEach { section ->
            item(key = "s${section.id}") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    SectionLabel(section.name, modifier = Modifier.padding(top = 2.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(YonimdaShape.Large)
                            .background(YonimdaColors.Surface)
                            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
                    ) {
                        section.items.forEachIndexed { i, item ->
                            if (i > 0) HorizontalDivider(color = YonimdaColors.Border2)
                            MenuItemRow(item, currency)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItemRow(item: MenuItemOut, currency: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!item.photoUrl.isNullOrBlank()) {
            NetworkImage(item.photoUrl, Modifier.size(48.dp), shape = YonimdaShape.Small)
        }
        Column(Modifier.weight(1f)) {
            Text(item.name, style = YonimdaText.RowTitle, color = YonimdaColors.Ink)
            if (!item.description.isNullOrBlank()) {
                Text(
                    item.description,
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Text2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Full-width column keeps the label on one line; the price stays aligned at the end.
            if (item.priceStale) {
                StalePriceLabel(stringResource(R.string.venue_price_stale), Modifier.padding(top = 4.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${item.priceText} $currency", style = YonimdaText.Price, color = YonimdaColors.Ink, maxLines = 1)
            if (!item.discountedText.isNullOrBlank()) DiscountBadge(item.discountedText)
        }
    }
}
