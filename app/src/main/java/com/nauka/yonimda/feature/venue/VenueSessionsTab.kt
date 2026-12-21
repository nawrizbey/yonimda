package com.nauka.yonimda.feature.venue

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Theaters
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.SessionTimeOut
import com.nauka.yonimda.data.api.model.ShowOut
import com.nauka.yonimda.ui.components.DiscountBadge
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.PhotoPlaceholder
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText

private val TimeText get() = YonimdaText.Price.copy(fontSize = YonimdaText.Label.fontSize)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionsTab(vm: VenueViewModel, isTheatre: Boolean, contentPadding: PaddingValues) {
    val ui by vm.sessions.collectAsStateWithLifecycle()
    val s = ui ?: SessionsUi()
    when (val load = s.load) {
        Load.Loading -> TabLoading()
        is Load.Error -> TabError(load.code, vm::retrySessions)
        is Load.Content -> {
            val data = load.data
            val currency = data.currencyText.ifBlank { stringResource(R.string.venue_currency) }
            val selectedDate = s.selectedDate ?: data.date
            val dateIndex = data.dates.indexOfFirst { it.date == selectedDate }.coerceAtLeast(0)
            var selectedSession by rememberSaveable(data.date) { mutableStateOf<Int?>(null) }

            PullToRefreshBox(isRefreshing = false, onRefresh = vm::retrySessions) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    if (data.dates.isNotEmpty()) {
                        stickyHeader(key = "dates") {
                            Column(Modifier.background(YonimdaColors.Surface2)) {
                                StickyChips(
                                    labels = data.dates.map { it.label },
                                    selected = dateIndex,
                                    onSelect = { i -> vm.selectDate(data.dates[i].date) },
                                )
                                if (s.refreshing) {
                                    LinearProgressIndicator(
                                        Modifier.fillMaxWidth().height(2.dp),
                                        color = YonimdaColors.Primary,
                                        trackColor = Color.Transparent,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "updated") { UpdatedLine(data.updatedText) }
                    if (data.shows.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(Icons.Outlined.EventBusy, stringResource(R.string.venue_sessions_empty))
                        }
                    }
                    items(data.shows, key = { it.showId }) { show ->
                        Box(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp)) {
                            if (isTheatre || show.kind == "play") {
                                PlayCard(show, currency)
                            } else {
                                MovieCard(show, currency, selectedSession) { selectedSession = it }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Poster(url: String?, label: String, width: Dp, height: Dp, radius: Dp) {
    val shape = RoundedCornerShape(radius)
    NetworkImage(
        url = url,
        modifier = Modifier.size(width, height),
        shape = shape,
        placeholder = {
            PhotoPlaceholder(Modifier.fillMaxSize(), icon = Icons.Outlined.Theaters, label = label, stripeWidth = 10.dp, shape = shape)
        },
    )
}

/** Cinema (Seanslar design): poster 72×104, title + price, meta, selectable time buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovieCard(show: ShowOut, currency: String, selectedSession: Int?, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Poster(show.posterUrl, stringResource(R.string.venue_poster), 72.dp, 104.dp, 10.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    show.title,
                    style = YonimdaText.CardTitle,
                    color = YonimdaColors.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                show.priceText?.takeIf { it.isNotBlank() }?.let {
                    Text("$it $currency", style = TimeText, color = YonimdaColors.Ink, maxLines = 1)
                }
            }
            if (show.metaText.isNotBlank()) {
                Text(
                    show.metaText,
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (!show.discountedText.isNullOrBlank()) {
                DiscountBadge(show.discountedText, Modifier.padding(top = 6.dp))
            }
            FlowRow(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                show.times.forEach { t ->
                    TimeButton(t, selected = t.sessionId == selectedSession, onClick = { onSelect(t.sessionId) })
                }
            }
            val sel = show.times.firstOrNull { it.sessionId == selectedSession }
            if (sel != null && !sel.hall.isNullOrBlank()) {
                Text(
                    "${sel.time} · ${sel.hall}",
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TimeButton(t: SessionTimeOut, selected: Boolean, onClick: () -> Unit) {
    val shape = YonimdaShape.Small
    val past = t.isPast
    val pastCd = stringResource(R.string.venue_time_past_cd, t.time)
    val bg = when {
        past -> YonimdaColors.Surface2
        selected -> YonimdaColors.Primary
        else -> YonimdaColors.Surface
    }
    val fg = when {
        past -> YonimdaColors.Text3
        selected -> Color.White
        else -> YonimdaColors.Primary
    }
    Box(
        Modifier
            .widthIn(min = 52.dp)
            .height(44.dp)
            .clip(shape)
            .background(bg)
            .border(2.dp, if (past) Color.Transparent else YonimdaColors.Primary, shape)
            .then(
                if (past) {
                    Modifier.semantics { disabled(); contentDescription = pastCd }
                } else {
                    Modifier
                        .semantics {
                            this.selected = selected
                            t.hall?.takeIf { it.isNotBlank() }?.let { contentDescription = "${t.time}, $it" }
                        }
                        .clickable(role = Role.RadioButton, onClick = onClick)
                }
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(t.time, style = TimeText, color = fg, textDecoration = if (past) TextDecoration.LineThrough else null)
    }
}

/** Theatre (Spektakl design): poster 64×88, title, meta, time pills, price + discount badge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayCard(show: ShowOut, currency: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Poster(show.posterUrl, stringResource(R.string.venue_afisha_placeholder), 64.dp, 88.dp, 8.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(show.title, style = YonimdaText.CardTitle, color = YonimdaColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (show.metaText.isNotBlank()) {
                Text(show.metaText, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (show.times.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    show.times.forEach { t ->
                        val pastCd = stringResource(R.string.venue_time_past_cd, t.time)
                        Box(
                            Modifier
                                .height(30.dp)
                                .background(if (t.isPast) YonimdaColors.Surface2 else YonimdaColors.PrimarySoft, RoundedCornerShape(8.dp))
                                .then(if (t.isPast) Modifier.semantics { contentDescription = pastCd } else Modifier)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                t.time,
                                style = TimeText,
                                color = if (t.isPast) YonimdaColors.Text3 else YonimdaColors.Primary,
                                textDecoration = if (t.isPast) TextDecoration.LineThrough else null,
                            )
                        }
                    }
                }
            }
            if (!show.priceText.isNullOrBlank() || !show.discountedText.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    show.priceText?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "$it $currency",
                            style = YonimdaText.Price.copy(fontSize = YonimdaText.Price.fontSize * 1.125f),
                            color = YonimdaColors.Ink,
                            maxLines = 1,
                        )
                    }
                    show.discountedText?.takeIf { it.isNotBlank() }?.let { DiscountBadge(it) }
                }
            }
        }
    }
}
