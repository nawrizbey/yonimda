package com.nauka.yonimda.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.BudgetResult
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.IconWell
import com.nauka.yonimda.ui.components.IconWellStyle
import com.nauka.yonimda.ui.components.ListDivider
import com.nauka.yonimda.ui.components.ListGroup
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.SearchField
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.VenueCardUi
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText

/** Qidiruv (design/Qidiruv.dc.html). */
@Composable
fun SearchScreen(onBack: () -> Unit, onVenue: (Int) -> Unit, onCategory: (String) -> Unit, onBudget: (String) -> Unit) {
    val container = LocalAppContainer.current
    val vm: SearchViewModel = viewModel { SearchViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(darkIcons = true)

    val submit = {
        val q = state.query.trim()
        if (q.isNotEmpty()) {
            if (looksLikeBudget(q)) onBudget(q) else vm.submit()
        }
    }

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
            onSearch = submit,
            placeholder = stringResource(R.string.ui_search_hint),
        )
        val q = state.query.trim()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                q.isEmpty() -> SuggestionsList(
                    examples = state.suggestions.budgetExamples,
                    recent = state.suggestions.recent,
                    onExample = onBudget,
                    onRecent = { vm.onQueryChange(it) },
                )
                state.result == null && state.error != null -> ErrorState(
                    message = apiErrorText(state.error),
                    onRetry = vm::retry,
                    isNetwork = state.error == "network",
                )
                state.result == null -> LoadingState()
                else -> ResultsList(
                    query = state.resultQuery,
                    categories = state.result?.categories.orEmpty(),
                    venues = state.venues,
                    totalVenues = state.result?.totalVenues ?: 0,
                    budget = state.result?.budget,
                    onCategory = onCategory,
                    onVenue = onVenue,
                    onBudget = { onBudget(state.resultQuery) },
                )
            }
            if (state.loading && state.result != null && q.isNotEmpty()) {
                LinearProgressIndicator(
                    color = YonimdaColors.Primary,
                    trackColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
internal fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    placeholder: String,
    autoFocus: Boolean = true,
    below: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(YonimdaColors.Surface)) {
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.ui_back),
                        tint = YonimdaColors.Ink,
                        modifier = Modifier.size(22.dp),
                    )
                }
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = placeholder,
                    onSearch = onSearch,
                    autoFocus = autoFocus,
                    modifier = Modifier.weight(1f),
                )
            }
            below()
        }
        HorizontalDivider(color = YonimdaColors.Border)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionsList(
    examples: List<String>,
    recent: List<String>,
    onExample: (String) -> Unit,
    onRecent: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        if (examples.isNotEmpty()) {
            item(key = "by_price") {
                Column {
                    SectionLabel(stringResource(R.string.search_by_price), Modifier.padding(top = 4.dp))
                    SuggestionChips(examples, onExample)
                }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") {
                Column {
                    SectionLabel(stringResource(R.string.search_recent), Modifier.padding(top = 8.dp))
                    SuggestionChips(recent, onRecent)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionChips(texts: List<String>, onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        texts.forEach { t ->
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onClick(t) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(40.dp)
                        .clip(YonimdaShape.Small)
                        .background(YonimdaColors.Surface)
                        .border(1.dp, YonimdaColors.Border, YonimdaShape.Small)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t, style = YonimdaText.Label, color = YonimdaColors.Ink, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ResultsList(
    query: String,
    categories: List<CategoryCount>,
    venues: List<VenueCardUi>,
    totalVenues: Int,
    budget: BudgetResult?,
    onCategory: (String) -> Unit,
    onVenue: (Int) -> Unit,
    onBudget: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        if (budget != null) {
            item(key = "budget") { BudgetBanner(budget, onBudget, Modifier.padding(top = 16.dp)) }
        }
        if (categories.isNotEmpty()) {
            item(key = "cat_label") { SectionLabel(stringResource(R.string.search_categories)) }
            item(key = "cats") {
                ListGroup {
                    categories.forEachIndexed { i, c ->
                        if (i > 0) ListDivider()
                        ResultRow(
                            title = highlight(c.name, query),
                            subtitle = pluralStringResource(R.plurals.search_venue_count, c.venueCount, c.venueCount),
                            icon = { IconWell(categoryIcon(c.icon.ifBlank { c.slug }), style = IconWellStyle.Primary, size = 44.dp) },
                            trailing = {
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
                                    tint = YonimdaColors.Text3, modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = { onCategory(c.slug) },
                        )
                    }
                }
            }
        }
        if (venues.isNotEmpty()) {
            item(key = "venue_label") { SectionLabel(stringResource(R.string.search_venues), Modifier.padding(top = 4.dp)) }
            item(key = "venues") {
                ListGroup {
                    venues.forEachIndexed { i, v ->
                        if (i > 0) ListDivider()
                        val sub = listOfNotNull(v.categoryName.takeIf { it.isNotBlank() }, v.address?.takeIf { it.isNotBlank() })
                            .joinToString(" · ")
                        ResultRow(
                            title = highlight(v.name, query),
                            subtitle = sub,
                            icon = { IconWell(categoryIcon(v.categoryIcon), style = IconWellStyle.Soft, size = 44.dp) },
                            trailing = { v.distanceText?.let { DistancePill(it, v.bearingDegrees) } },
                            onClick = { onVenue(v.id) },
                        )
                    }
                }
            }
            if (totalVenues > venues.size && categories.isNotEmpty()) {
                item(key = "all") {
                    Row(
                        Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(YonimdaShape.Small)
                            .clickable(role = Role.Button) { onCategory(categories.first().slug) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    ) {
                        Text(stringResource(R.string.search_all_results), style = YonimdaText.Label, color = YonimdaColors.Primary)
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
                            tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        if (categories.isEmpty() && venues.isEmpty() && budget == null) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.search_no_results),
                    subtitle = stringResource(R.string.search_no_results_hint),
                    modifier = Modifier.height(360.dp),
                )
            }
        }
    }
}

@Composable
private fun ResultRow(
    title: AnnotatedString,
    subtitle: String,
    icon: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(title, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

/** Blue 28dp distance pill with a direction arrow ("↗ 350 m"). */
@Composable
private fun DistancePill(text: String, bearing: Float?) {
    val cd = stringResource(R.string.ui_distance_cd, text)
    Row(
        Modifier
            .height(28.dp)
            .background(YonimdaColors.Primary, RoundedCornerShape(7.dp))
            .padding(start = 6.dp, end = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            Icons.Rounded.ArrowUpward, contentDescription = null, tint = Color.White,
            modifier = Modifier.size(14.dp).rotate(bearing ?: 0f),
        )
        Text(text, style = YonimdaText.Time, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun BudgetBanner(budget: BudgetResult, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val title = if (budget.total > 0) {
        pluralStringResource(R.plurals.search_budget_banner, budget.total, budget.total)
    } else {
        stringResource(R.string.search_budget_banner_empty)
    }
    val u = budget.understood
    val sub = listOfNotNull(u.what?.takeIf { it.isNotBlank() }, u.maxPriceText?.takeIf { it.isNotBlank() }, u.radiusText.takeIf { it.isNotBlank() })
        .joinToString(" · ")
    Row(
        modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.PrimarySoft)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconWell(Icons.Outlined.Sell, style = IconWellStyle.Accent, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) {
                Text(sub, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
            tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp),
        )
    }
}

/** [text] with every case-insensitive occurrence of [query] coloured primary (as in the design). */
internal fun highlight(text: String, query: String): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            val at = text.indexOf(q, startIndex = i, ignoreCase = true)
            if (at < 0) {
                append(text.substring(i))
                break
            }
            append(text.substring(i, at))
            withStyle(SpanStyle(color = YonimdaColors.Primary)) { append(text.substring(at, at + q.length)) }
            i = at + q.length
        }
    }
}
