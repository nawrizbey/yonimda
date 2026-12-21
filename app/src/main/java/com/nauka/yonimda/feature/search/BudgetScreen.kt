package com.nauka.yonimda.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.BudgetItem
import com.nauka.yonimda.data.api.model.Understood
import com.nauka.yonimda.feature.category.pagingFooter
import com.nauka.yonimda.ui.components.DemoPill
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.InfoNote
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.StalePriceLabel
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.BarlowSemiCondensed
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.flow.distinctUntilChanged

/** Narx boʻyicha qidiruv (design/Byudjet.dc.html). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(query: String, onBack: () -> Unit, onVenue: (Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: BudgetViewModel = viewModel(key = "budget_$query") { BudgetViewModel(container, query) }
    val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(darkIcons = true)

    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2)
            .imePadding(),
    ) {
        SearchBar(
            query = state.query,
            onQueryChange = vm::onQueryChange,
            onBack = onBack,
            onSearch = { vm.search() },
            placeholder = stringResource(R.string.search_budget_hint),
            autoFocus = false,
            below = { state.understood?.let { UnderstoodBox(it) } },
        )

        val listState = rememberLazyListState()
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
            }.distinctUntilChanged().collect { if (it) vm.loadMore() }
        }

        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { vm.search(refresh = true) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loading -> LoadingState()
                state.error != null -> ErrorState(
                    message = apiErrorText(state.error),
                    onRetry = { vm.search() },
                    isNetwork = state.error == "network",
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.items.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                icon = Icons.Outlined.Sell,
                                title = stringResource(R.string.search_budget_empty),
                                modifier = Modifier.height(260.dp),
                            )
                        }
                    } else {
                        item(key = "count") {
                            Row(
                                Modifier.fillMaxWidth().height(24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    pluralStringResource(R.plurals.search_budget_count, state.total, state.total),
                                    style = YonimdaText.Button,
                                    color = YonimdaColors.Ink,
                                )
                                Text(
                                    stringResource(R.string.search_budget_cheapest_first),
                                    style = YonimdaText.Secondary,
                                    color = YonimdaColors.Text2,
                                )
                            }
                        }
                        itemsIndexed(state.items, key = { i, it -> "${it.itemId}_${it.venue.id}_$i" }) { _, item ->
                            BudgetItemCard(item, onClick = { onVenue(item.venue.id) })
                        }
                    }
                    pagingFooter(state.loadingMore, state.loadMoreFailed, vm::retryLoadMore)
                    item(key = "note") {
                        InfoNote(
                            AnnotatedString.fromHtml(stringResource(R.string.search_budget_note)),
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            icon = Icons.Outlined.Info,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnderstoodBox(u: Understood) {
    val parts = listOfNotNull(
        u.what?.takeIf { it.isNotBlank() }?.let { R.string.search_budget_what to it },
        u.maxPriceText?.takeIf { it.isNotBlank() }?.let { R.string.search_budget_price to it },
        u.radiusText.takeIf { it.isNotBlank() }?.let { R.string.search_budget_distance to it },
    )
    if (parts.isEmpty()) return
    Column(
        Modifier.padding(start = 12.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.search_budget_understood), style = YonimdaText.OverlineSmall, color = YonimdaColors.Primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            parts.forEach { (label, value) ->
                Row(
                    Modifier
                        .height(32.dp)
                        .background(YonimdaColors.PrimarySoft, RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(stringResource(label), style = YonimdaText.Secondary, color = YonimdaColors.Text2, maxLines = 1)
                    Text(
                        value,
                        style = YonimdaText.Secondary.copy(fontWeight = FontWeight.Bold),
                        color = YonimdaColors.Ink,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetItemCard(item: BudgetItem, onClick: () -> Unit) {
    val currency = stringResource(R.string.search_budget_currency)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    item.venue.name,
                    style = YonimdaText.CardTitle,
                    color = YonimdaColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.venue.isDemo) DemoPill()
            }
            Text(
                buildAnnotatedString {
                    append(item.priceText.ifBlank { item.price.toString() })
                    append(' ')
                    withStyle(SpanStyle(fontSize = 14.sp, color = YonimdaColors.Text2)) { append(currency) }
                },
                style = YonimdaText.Price.copy(fontSize = 20.sp, lineHeight = 22.sp, fontFamily = BarlowSemiCondensed),
                color = YonimdaColors.Ink,
                maxLines = 1,
            )
        }
        val what = listOfNotNull(item.itemName.takeIf { it.isNotBlank() }, item.itemDescription?.takeIf { it.isNotBlank() })
            .joinToString(", ")
        if (what.isNotBlank()) {
            Text(what, style = YonimdaText.Secondary, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Offer-only venues (no percent) have no discounted price: show their offer text instead.
            val offer = item.venue.studentOffer?.takeIf { it.isNotBlank() }
                ?: item.venue.badge?.takeIf { it.isNotBlank() && (item.venue.discountPercent ?: 0) <= 0 }
            val discounted = item.discountedText?.takeIf { it.isNotBlank() } ?: offer
            if (discounted != null) {
                Row(
                    Modifier
                        .widthIn(max = 170.dp)
                        .height(22.dp)
                        .background(YonimdaColors.Accent, YonimdaShape.Badge)
                        .padding(start = 5.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(Icons.Outlined.Sell, contentDescription = null, tint = YonimdaColors.Ink, modifier = Modifier.size(12.dp))
                    Text(
                        discounted,
                        style = YonimdaText.Badge,
                        color = YonimdaColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            } else {
                item.noDiscountText?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 1)
                }
            }
            // A stale price (> 14 days) replaces "Narx: N kun oldin" with an amber "Eskirgan narx".
            val updated = item.priceUpdatedText?.takeIf { it.isNotBlank() && !item.priceStale }
            val meta = listOfNotNull(item.venue.distanceText?.takeIf { it.isNotBlank() }, updated)
                .joinToString("  ·  ")
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (item.priceStale) StalePriceLabel(stringResource(R.string.search_budget_price_stale))
        }
    }
}
