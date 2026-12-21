package com.nauka.yonimda.feature.business

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.model.BusinessVenueOut
import com.nauka.yonimda.data.api.model.DemandOut
import com.nauka.yonimda.data.api.model.MetricOut
import com.nauka.yonimda.data.api.model.Period
import com.nauka.yonimda.data.api.model.PriceCompareOut
import com.nauka.yonimda.data.api.model.SubscriptionOut
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.ListDivider
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.YonimdaHeader
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.BarlowSemiCondensed
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessScreen(onBack: () -> Unit, onScan: () -> Unit, onLogin: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val vm: BusinessViewModel = viewModel { BusinessViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()

    StatusBarIcons(darkIcons = false)

    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2)
    ) {
        val venues = state.venues
        if (venues !is VenuesState.Ready) {
            YonimdaTopBar(title = stringResource(R.string.business_panel_title), onBack = onBack)
            Box(Modifier.weight(1f)) {
                when (venues) {
                    VenuesState.Loading -> LoadingState()
                    VenuesState.LoginRequired -> EmptyState(
                        icon = Icons.Outlined.Storefront,
                        title = stringResource(R.string.business_forbidden_title),
                        subtitle = stringResource(R.string.business_login_required),
                        actionLabel = stringResource(R.string.business_login_action),
                        onAction = onLogin,
                    )
                    VenuesState.Forbidden -> EmptyState(
                        icon = Icons.Outlined.Storefront,
                        title = stringResource(R.string.business_forbidden_title),
                        subtitle = stringResource(R.string.business_forbidden_text),
                    )
                    is VenuesState.Error -> ErrorState(
                        message = apiErrorText(venues.code),
                        onRetry = vm::loadVenues,
                        isNetwork = venues.code == ApiErrors.NETWORK,
                    )
                    is VenuesState.Ready -> Unit
                }
            }
            return@Column
        }

        val selected = state.selected ?: return@Column
        PanelHeader(
            venues = venues.venues,
            selected = selected,
            period = state.period,
            onBack = onBack,
            onVenue = vm::selectVenue,
            onPeriod = vm::selectPeriod,
        )
        Box(Modifier.weight(1f)) {
            val data = state.data
            when {
                data.loading -> LoadingState()
                data.error != null && data.stats == null -> ErrorState(
                    message = apiErrorText(data.error),
                    onRetry = vm::refresh,
                    isNetwork = data.error == ApiErrors.NETWORK,
                )
                else -> PullToRefreshBox(
                    isRefreshing = data.refreshing,
                    onRefresh = vm::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                    ) {
                        MetricsGrid(data.stats?.metrics.orEmpty())
                        SectionLabel(stringResource(R.string.business_demand_title), Modifier.padding(top = 2.dp))
                        DemandCard(data.demand)
                        SectionLabel(stringResource(R.string.business_prices_title), Modifier.padding(top = 2.dp))
                        PricesCard(data.prices)
                        SubscriptionRow(selected.subscription, Modifier.padding(top = 10.dp))
                    }
                }
            }
            if (state.data.updating) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = YonimdaColors.Primary,
                    trackColor = Color.Transparent,
                )
            }
        }
        // Prominent scan button
        Box(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.Surface)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            PrimaryButton(
                text = stringResource(R.string.business_scan),
                onClick = onScan,
                icon = Icons.Rounded.QrCodeScanner,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            )
        }
    }
}

@Composable
private fun PanelHeader(
    venues: List<BusinessVenueOut>,
    selected: BusinessVenueOut,
    period: String,
    onBack: () -> Unit,
    onVenue: (Int) -> Unit,
    onPeriod: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val many = venues.size > 1
    YonimdaHeader(contentPadding = PaddingValues(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.ui_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            Box(Modifier.weight(1f)) {
                val pickLabel = stringResource(R.string.business_pick_venue)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .then(
                            if (many) Modifier.clickable(role = Role.Button, onClickLabel = pickLabel) { menuOpen = true }
                            else Modifier
                        ),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            selected.venue.name,
                            style = YonimdaText.ScreenTitle.copy(fontSize = 22.sp, lineHeight = 26.sp),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { heading() },
                        )
                        if (many) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                    Text(
                        stringResource(R.string.business_panel_title),
                        style = YonimdaText.Caption,
                        color = YonimdaColors.PrimarySoft2,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    venues.forEach { v ->
                        DropdownMenuItem(
                            text = { Text(v.venue.name, style = YonimdaText.RowTitle) },
                            onClick = {
                                menuOpen = false
                                onVenue(v.venue.id)
                            },
                            trailingIcon = if (v.venue.id == selected.venue.id) {
                                { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YonimdaColors.Primary) }
                            } else null,
                        )
                    }
                }
            }
            if (selected.venue.isVerified) {
                Row(
                    Modifier
                        .height(26.dp)
                        .background(Color.White, RoundedCornerShape(7.dp))
                        .padding(start = 6.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YonimdaColors.Open, modifier = Modifier.size(15.dp))
                    Text(
                        stringResource(R.string.business_verified),
                        style = YonimdaText.Caption.copy(fontWeight = FontWeight.Bold),
                        color = YonimdaColors.Open,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PeriodSwitch(period, onPeriod, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun PeriodSwitch(period: String, onPeriod: (String) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        Period.TODAY to stringResource(R.string.business_period_today),
        Period.WEEK to stringResource(R.string.business_period_week),
        Period.MONTH to stringResource(R.string.business_period_month),
    )
    val groupCd = stringResource(R.string.business_period_cd)
    Row(
        modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.18f), YonimdaShape.Medium)
            .padding(3.dp)
            .selectableGroup()
            .semantics { contentDescription = groupCd },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (key, label) ->
            val selected = key == period
            Box(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .background(if (selected) Color.White else Color.Transparent, RoundedCornerShape(9.dp))
                    .selectable(selected = selected, role = Role.Tab, onClick = { onPeriod(key) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = YonimdaText.Secondary.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) YonimdaColors.Primary else Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun metricIcon(key: String): ImageVector = when (key) {
    "qr_visit" -> Icons.Outlined.QrCode2
    "view" -> Icons.Outlined.Visibility
    "direction" -> Icons.Outlined.NearMe
    "call" -> Icons.Outlined.Call
    else -> Icons.Outlined.Insights
}

@Composable
private fun MetricsGrid(metrics: List<MetricOut>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m -> MetricCard(m, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricCard(m: MetricOut, modifier: Modifier = Modifier) {
    val change = m.changeText?.takeIf { it.isNotBlank() }
    val changeColor = when {
        (m.changePercent ?: 0) > 0 -> YonimdaColors.Open
        (m.changePercent ?: 0) < 0 -> YonimdaColors.Closed
        else -> YonimdaColors.Text2
    }
    Column(
        modifier
            .height(84.dp)
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(metricIcon(m.key), contentDescription = null, tint = YonimdaColors.Text2, modifier = Modifier.size(16.dp))
            // "qr_visit" counts redeemed student discounts: use the local label for it.
            val label = if (m.key == "qr_visit") stringResource(R.string.business_metric_qr_visit) else m.label
            Text(
                label,
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                m.valueText.ifBlank { m.value.toString() },
                style = YonimdaText.Price.copy(fontFamily = BarlowSemiCondensed, fontSize = 28.sp, lineHeight = 30.sp),
                color = YonimdaColors.Ink,
                maxLines = 1,
            )
            if (change != null) {
                Text(
                    change,
                    style = YonimdaText.Caption.copy(fontWeight = FontWeight.Bold),
                    color = changeColor,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun CardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp)
    ) { content() }
}

@Composable
private fun DemandCard(items: List<DemandOut>) {
    CardBox {
        if (items.isEmpty()) {
            Text(stringResource(R.string.business_demand_empty), style = YonimdaText.Secondary, color = YonimdaColors.Text2)
            return@CardBox
        }
        val max = items.maxOf { it.count }.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { d ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            d.label,
                            style = YonimdaText.Secondary.copy(fontWeight = FontWeight.SemiBold),
                            color = YonimdaColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            d.countText.ifBlank { d.count.toString() },
                            style = YonimdaText.Secondary.copy(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold),
                            color = YonimdaColors.Ink,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(YonimdaColors.PrimarySoft, RoundedCornerShape(4.dp))
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(d.count.toFloat() / max)
                                .background(YonimdaColors.Primary, RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PricesCard(items: List<PriceCompareOut>) {
    CardBox {
        if (items.isEmpty()) {
            Text(stringResource(R.string.business_prices_empty), style = YonimdaText.Secondary, color = YonimdaColors.Text2)
            return@CardBox
        }
        Column {
            items.forEachIndexed { i, p ->
                if (i > 0) ListDivider(Modifier.padding(vertical = 10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(YonimdaColors.PrimarySoft, YonimdaShape.Small),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Sell, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.business_price_line, p.itemName, p.priceText.ifBlank { p.price.toString() }),
                            style = YonimdaText.Button,
                            color = YonimdaColors.Ink,
                        )
                        if (p.text.isNotBlank()) {
                            Text(p.text, style = YonimdaText.Caption.copy(lineHeight = 17.sp), color = YonimdaColors.Text2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionRow(sub: SubscriptionOut, modifier: Modifier = Modifier) {
    val plan = sub.planName?.takeIf { it.isNotBlank() }
    val detail = sub.detailText?.takeIf { it.isNotBlank() }
    if (plan == null && sub.text.isBlank()) return
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(YonimdaColors.PrimarySoft, YonimdaShape.Medium)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
        val text = if (plan != null) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(plan) }
                if (detail != null) { append(" · "); append(detail) }
            }
        } else {
            buildAnnotatedString { append(sub.text) }
        }
        Text(text, style = YonimdaText.Secondary, color = YonimdaColors.Ink, modifier = Modifier.weight(1f))
    }
}

