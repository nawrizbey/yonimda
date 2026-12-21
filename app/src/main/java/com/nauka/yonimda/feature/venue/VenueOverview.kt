package com.nauka.yonimda.feature.venue

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.ui.components.DemoPill
import com.nauka.yonimda.ui.components.DistanceTile
import com.nauka.yonimda.ui.components.FloatingIconButton
import com.nauka.yonimda.ui.components.InfoNote
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.NumberPill
import com.nauka.yonimda.ui.components.PhotoPlaceholder
import com.nauka.yonimda.ui.components.RatingRow
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.SegmentedTabs
import com.nauka.yonimda.ui.components.StatusDot
import com.nauka.yonimda.ui.components.bearingDegrees
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.components.openColor
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText

private val HeroHeight = 206.dp
private val PanelTop = 182.dp

@Composable
internal fun VenueOverview(
    venue: VenueDetail,
    vm: VenueViewModel,
    tabLabels: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onRoute: () -> Unit,
    onCall: (() -> Unit)?,
) {
    val favorite by vm.favorite.collectAsStateWithLifecycle()
    var viewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth()) {
                HeroPhotos(venue, onOpen = { viewerIndex = it })
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = PanelTop)
                        .background(YonimdaColors.Surface, YonimdaShape.Sheet)
                        .padding(start = 20.dp, end = 20.dp, top = 18.dp)
                ) {
                    TitleBlock(venue)
                    venue.discount?.let { d ->
                        val percent = d.percent?.takeIf { it > 0 }
                        val note = d.note?.takeIf { it.isNotBlank() }
                        // Offer-only venues: no percent, the note is the headline ("Choy bepul").
                        if (percent != null || note != null) DiscountBanner(percent, note, d.hours)
                    }
                    if (venue.isDemo) {
                        InfoNote(
                            stringResource(R.string.venue_demo_note),
                            Modifier.padding(top = 12.dp).fillMaxWidth(),
                            icon = Icons.Outlined.Info,
                        )
                    }
                }
                HeroButtons(
                    favorite = favorite,
                    onBack = onBack,
                    onShare = onShare,
                    onFavorite = vm::toggleFavorite,
                )
            }
        }
        item(key = "tabs") {
            SegmentedTabs(
                tabs = tabLabels,
                selected = selectedTab,
                onSelect = onSelectTab,
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 12.dp),
            )
        }
        item(key = "info") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                OverviewInfo(venue, onCall)
                MiniMap(venue, onRoute)
                if (!venue.description.isNullOrBlank()) {
                    SectionLabel(stringResource(R.string.venue_about))
                    Text(venue.description, style = YonimdaText.Body, color = YonimdaColors.Ink)
                }
            }
        }
    }

    viewerIndex?.let { start ->
        PhotoViewer(photos = venue.photos, startIndex = start, onDismiss = { viewerIndex = null })
    }
}

@Composable
private fun HeroPhotos(venue: VenueDetail, onOpen: (Int) -> Unit) {
    val photos = venue.photos
    Box(Modifier.fillMaxWidth().height(HeroHeight)) {
        if (photos.isEmpty()) {
            PhotoPlaceholder(
                Modifier.fillMaxSize(),
                label = stringResource(R.string.venue_photo_placeholder),
                iconSize = 28.dp,
                stripeWidth = 14.dp,
            )
        } else {
            val pager = rememberPagerState { photos.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                NetworkImage(
                    url = photos[page],
                    contentDescription = stringResource(R.string.venue_photo_cd, page + 1, photos.size),
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(role = Role.Image) { onOpen(page) },
                    placeholder = { PhotoPlaceholder(Modifier.fillMaxSize(), stripeWidth = 14.dp) },
                )
            }
            val total = maxOf(venue.photoCount, photos.size)
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 36.dp)
                    .height(28.dp)
                    .background(YonimdaColors.Scrim, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Image, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(
                    stringResource(R.string.venue_photo_counter, pager.currentPage + 1, total),
                    style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun HeroButtons(favorite: Boolean, onBack: () -> Unit, onShare: () -> Unit, onFavorite: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FloatingIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.venue_back), onBack)
        Spacer(Modifier.weight(1f))
        FloatingIconButton(Icons.Outlined.Share, stringResource(R.string.venue_share), onShare)
        Spacer(Modifier.width(4.dp))
        FloatingIconButton(
            if (favorite) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
            stringResource(if (favorite) R.string.venue_favorite_remove else R.string.venue_favorite_add),
            onFavorite,
            tint = if (favorite) YonimdaColors.Primary else YonimdaColors.Ink,
        )
    }
}

@Composable
private fun TitleBlock(venue: VenueDetail) {
    val container = LocalAppContainer.current
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Row(
                Modifier.height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(24.dp).background(YonimdaColors.Primary, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        categoryIcon(venue.category.icon.ifBlank { venue.category.slug }), null,
                        tint = Color.White, modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    venue.category.name.uppercase(),
                    style = YonimdaText.Overline,
                    color = YonimdaColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (venue.isDemo) DemoPill()
            }
            Text(
                venue.name,
                style = YonimdaText.VenueTitle,
                color = YonimdaColors.Ink,
                modifier = Modifier.padding(top = 6.dp).semantics { heading() },
            )
            RatingRow(
                rating = venue.rating,
                text = pluralStringResource(R.plurals.venue_reviews_count, venue.ratingCount, venue.ratingCount),
                ratingCount = venue.ratingCount,
                large = true,
                modifier = Modifier.padding(top = 6.dp).heightIn(min = 22.dp),
            )
        }
        if (!venue.distanceText.isNullOrBlank()) {
            val here = container.location.lastKnown
            DistanceTile(
                venue.distanceText,
                size = 76.dp,
                bearingDegrees = here?.let { bearingDegrees(it.lat, it.lng, venue.lat, venue.lng) },
            )
        }
    }
}

@Composable
private fun DiscountBanner(percent: Int?, note: String?, hours: String?) {
    val text = listOfNotNull(
        percent?.let { stringResource(R.string.venue_student_discount, it) },
        note?.takeIf { it.isNotBlank() },
        hours?.takeIf { it.isNotBlank() }?.let(::prettyRange),
    ).joinToString(" · ")
    Row(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(YonimdaColors.Accent, YonimdaShape.Medium)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.Sell, null, tint = YonimdaColors.Ink, modifier = Modifier.size(18.dp))
        Text(text, style = YonimdaText.Label.copy(fontWeight = FontWeight.Bold), color = YonimdaColors.Ink)
    }
}

@Composable
private fun OverviewInfo(venue: VenueDetail, onCall: (() -> Unit)?) {
    if (!venue.landmark.isNullOrBlank()) {
        Row(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .background(YonimdaColors.PrimarySoft, YonimdaShape.Medium)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(36.dp).background(YonimdaColors.Primary, YonimdaShape.Small),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Flag, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.venue_landmark), style = YonimdaText.OverlineSmall, color = YonimdaColors.Primary)
                Text(venue.landmark, style = YonimdaText.Label, color = YonimdaColors.Ink)
            }
        }
    }

    val rows = mutableListOf<@Composable () -> Unit>()
    if (!venue.address.isNullOrBlank()) rows += {
        InfoRow(Icons.Outlined.Place) {
            Text(venue.address, style = YonimdaText.Body, color = YonimdaColors.Ink, modifier = Modifier.weight(1f))
        }
    }
    if (venue.hoursLines.isNotEmpty() || venue.open != null) rows += {
        InfoRow(Icons.Outlined.Schedule) {
            Text(
                venue.hoursLines.joinToString("\n") { prettyRange(it) }.ifEmpty { venue.open?.text.orEmpty() },
                style = YonimdaText.Body,
                color = YonimdaColors.Ink,
                modifier = Modifier.weight(1f),
            )
            venue.open?.let { open ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(open.isOpen)
                    Text(
                        open.label.ifBlank { stringResource(if (open.isOpen) R.string.ui_open else R.string.ui_closed) },
                        style = YonimdaText.Secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = openColor(open.isOpen),
                    )
                }
            }
        }
    }
    if (!venue.phone.isNullOrBlank()) rows += {
        InfoRow(Icons.Outlined.Call, onClick = onCall) {
            Text(venue.phone, style = YonimdaText.Body, color = YonimdaColors.Ink, modifier = Modifier.weight(1f))
        }
    }
    venue.transit?.takeIf { it.stop.isNotBlank() }?.let { t ->
        rows += {
            InfoRow(Icons.Outlined.DirectionsBus, minHeight = 56.dp) {
                Column(Modifier.weight(1f)) {
                    Text(t.stop, style = YonimdaText.Label, color = YonimdaColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    t.distanceText?.takeIf { it.isNotBlank() }?.let {
                        Text(stringResource(R.string.venue_transit_walk, it), style = YonimdaText.Caption, color = YonimdaColors.Text2)
                    }
                }
                if (t.routes.isNotEmpty()) {
                    val cd = stringResource(R.string.venue_routes_cd, t.routes.joinToString(", "))
                    Row(
                        Modifier.clearAndSetSemantics { contentDescription = cd },
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) { t.routes.take(5).forEach { NumberPill(it) } }
                }
            }
        }
    }
    Column(Modifier.padding(top = 6.dp)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(color = YonimdaColors.Border2)
            row()
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    minHeight: Dp = 50.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(36.dp).background(YonimdaColors.Surface2, YonimdaShape.Small),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = YonimdaColors.Ink, modifier = Modifier.size(20.dp)) }
        content()
    }
}

/** Static stylised map preview with the venue pin and the walking line; opens directions. */
@Composable
private fun MiniMap(venue: VenueDetail, onRoute: () -> Unit) {
    val label = venue.walk?.let { stringResource(R.string.venue_walk_line, it.distanceText, it.minutes) }
        ?: venue.distanceText
    val cd = stringResource(R.string.venue_open_route_cd)
    Box(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .height(104.dp)
            .clip(YonimdaShape.Map)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Map)
            .clickable(role = Role.Button, onClick = onRoute)
            .semantics { contentDescription = listOfNotNull(cd, label).joinToString(". ") },
    ) {
        Canvas(Modifier.fillMaxSize().background(YonimdaColors.MapBackground)) {
            rotate(-7f) {
                val d = density
                val blocks = Color(0xFFD8DFE8)
                val step = 46f * d
                var y = -step
                while (y < size.height + step) {
                    var x = -step
                    while (x < size.width + step) {
                        drawRect(blocks, Offset(x + 6 * d, y + 6 * d), Size(step - 20 * d, step - 22 * d))
                        x += step
                    }
                    y += step
                }
                drawRect(Color(0xFFD2E7D5), Offset(size.width * 0.62f, size.height * 0.55f), Size(64f * d, 70f * d))
                val minor = 4f * d
                val major = 10f * d
                val edge = Color(0xFFCDD5DF)
                listOf(0.2f, 0.45f, 0.75f).forEach { fx ->
                    drawLine(Color.White, Offset(size.width * fx, -100f), Offset(size.width * fx, size.height + 100f), minor)
                }
                listOf(0.3f, 0.85f).forEach { fy ->
                    drawLine(Color.White, Offset(-100f, size.height * fy), Offset(size.width + 100f, size.height * fy), minor)
                }
                drawLine(edge, Offset(size.width * 0.33f, -100f), Offset(size.width * 0.33f, size.height + 100f), major + 2 * d)
                drawLine(Color.White, Offset(size.width * 0.33f, -100f), Offset(size.width * 0.33f, size.height + 100f), major)
                drawLine(edge, Offset(-100f, size.height * 0.6f), Offset(size.width + 100f, size.height * 0.6f), major + 2 * d)
                drawLine(Color.White, Offset(-100f, size.height * 0.6f), Offset(size.width + 100f, size.height * 0.6f), major)
            }
        }
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .shadow(4.dp, YonimdaShape.Small)
                    .size(36.dp)
                    .background(YonimdaColors.Accent, YonimdaShape.Small),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    categoryIcon(venue.category.icon.ifBlank { venue.category.slug }), null,
                    tint = YonimdaColors.Ink, modifier = Modifier.size(20.dp),
                )
            }
            Box(
                Modifier
                    .offset(y = (-6).dp)
                    .size(10.dp)
                    .rotate(45f)
                    .background(YonimdaColors.Accent, RoundedCornerShape(2.dp))
            )
        }
        if (!label.isNullOrBlank()) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .shadow(3.dp, RoundedCornerShape(8.dp))
                    .height(30.dp)
                    .background(YonimdaColors.Surface, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold), color = YonimdaColors.Ink, maxLines = 1)
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .shadow(3.dp, RoundedCornerShape(8.dp))
                .size(30.dp)
                .background(YonimdaColors.Surface, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.NorthEast, null, tint = YonimdaColors.Primary, modifier = Modifier.size(16.dp)) }
    }
}

/** Full-screen photo pager (venue photos, review photos). */
@Composable
internal fun PhotoViewer(photos: List<String>, startIndex: Int, onDismiss: () -> Unit) {
    if (photos.isEmpty()) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, photos.lastIndex)) { photos.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                NetworkImage(
                    url = photos[page],
                    contentDescription = stringResource(R.string.venue_photo_cd, page + 1, photos.size),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { Box(Modifier.fillMaxSize()) },
                )
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.venue_close), tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.venue_photo_counter, pager.currentPage + 1, photos.size),
                    style = YonimdaText.Label,
                    color = Color.White,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }
    }
}
