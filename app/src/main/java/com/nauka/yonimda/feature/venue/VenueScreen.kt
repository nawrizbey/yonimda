package com.nauka.yonimda.feature.venue

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.EventIn
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.ui.components.DemoPill
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.RatingPill
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.SegmentedTabs
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.launch

private val KNOWN_TABS = setOf(TAB_OVERVIEW, TAB_MENU, TAB_SESSIONS, TAB_COURSES, TAB_REVIEWS)

/**
 * Venue page (Maskan / Menyu / Sharhlar / Seanslar / Spektakl / Kurslar designs).
 * Overview uses the photo header; the other tabs use a compact white header. "Yoʻnalish" and
 * "Qoʻngʻiroq" stay pinned at the bottom.
 */
@Composable
fun VenueScreen(venueId: Int, initialTab: String?, onBack: () -> Unit, onRoute: (Int) -> Unit, onLogin: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: VenueViewModel = viewModel(key = "venue-$venueId") { VenueViewModel(venueId, container) }
    val detail by vm.detail.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                VenueEvent.NeedLogin -> onLogin()
                is VenueEvent.Message -> {
                    snackbar.currentSnackbarData?.dismiss()
                    launch { snackbar.showSnackbar(context.getString(e.text)) }
                }
            }
        }
    }

    when (val d = detail) {
        Load.Loading -> BareScaffold(onBack) { LoadingState() }
        is Load.Error -> BareScaffold(onBack) {
            ErrorState(
                message = if (d.code == "not_found") stringResource(R.string.venue_err_not_found) else apiErrorText(d.code),
                onRetry = vm::retryDetail,
                isNetwork = d.code == "network",
            )
        }
        is Load.Content -> VenueContent(
            venue = d.data,
            vm = vm,
            initialTab = initialTab,
            snackbar = snackbar,
            onBack = onBack,
            onRoute = onRoute,
            onLogin = onLogin,
        )
    }
}

@Composable
private fun BareScaffold(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(YonimdaColors.Surface).statusBarsPadding()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.venue_back), tint = YonimdaColors.Ink)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun VenueContent(
    venue: VenueDetail,
    vm: VenueViewModel,
    initialTab: String?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRoute: (Int) -> Unit,
    onLogin: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabs = remember(venue.tabs) {
        venue.tabs.filter { it in KNOWN_TABS }.distinct().ifEmpty { listOf(TAB_OVERVIEW, TAB_REVIEWS) }
    }
    var selectedTab by rememberSaveable { mutableStateOf(initialTab?.takeIf { it in KNOWN_TABS } ?: TAB_OVERVIEW) }
    val currentTab = if (selectedTab in tabs) selectedTab else tabs.first()
    LaunchedEffect(currentTab) { vm.ensureTab(currentTab) }

    val isTheatre = venue.category.kind == "theatre"
    val tabLabels = tabs.map { tabLabel(it, isTheatre) }
    val onSelectTab: (Int) -> Unit = { i -> selectedTab = tabs[i] }

    val goRoute = {
        vm.sendEvent(EventIn.TYPE_DIRECTION)
        onRoute(venue.id)
    }
    val noDialer = stringResource(R.string.venue_err_no_dialer)
    val call: (() -> Unit)? = venue.phone?.takeIf { it.isNotBlank() }?.let { phone ->
        {
            vm.sendEvent(EventIn.TYPE_CALL)
            if (!context.dial(phone)) scope.launch { snackbar.showSnackbar(noDialer) }
        }
    }

    Scaffold(
        containerColor = if (currentTab == TAB_OVERVIEW) YonimdaColors.Surface else YonimdaColors.Surface2,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { ActionBar(onRoute = goRoute, onCall = call) },
    ) { padding ->
        val bottomPad = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp)
        if (currentTab == TAB_OVERVIEW) {
            VenueOverview(
                venue = venue,
                vm = vm,
                tabLabels = tabLabels,
                selectedTab = tabs.indexOf(currentTab),
                onSelectTab = onSelectTab,
                contentPadding = bottomPad,
                onBack = onBack,
                onShare = { context.shareVenue(venue) },
                onRoute = goRoute,
                onCall = call,
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                CompactHeader(
                    venue = venue,
                    tabLabels = tabLabels,
                    selectedTab = tabs.indexOf(currentTab),
                    onSelectTab = onSelectTab,
                    onBack = onBack,
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        TAB_MENU -> MenuTab(vm, bottomPad)
                        TAB_SESSIONS -> SessionsTab(vm, isTheatre, bottomPad)
                        TAB_COURSES -> CoursesTab(vm, bottomPad)
                        TAB_REVIEWS -> ReviewsTab(vm, bottomPad, onLogin)
                    }
                }
            }
        }
    }
}

@Composable
private fun tabLabel(tab: String, isTheatre: Boolean): String = stringResource(
    when (tab) {
        TAB_MENU -> R.string.venue_tab_menu
        TAB_SESSIONS -> if (isTheatre) R.string.venue_tab_afisha else R.string.venue_tab_sessions
        TAB_COURSES -> R.string.venue_tab_courses
        TAB_REVIEWS -> R.string.venue_tab_reviews
        else -> R.string.venue_tab_overview
    }
)

/** White header for the non-overview tabs: back, name, rating, then the tabs. */
@Composable
private fun CompactHeader(
    venue: VenueDetail,
    tabLabels: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(YonimdaColors.Surface).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.venue_back),
                    tint = YonimdaColors.Ink, modifier = Modifier.size(22.dp),
                )
            }
            Text(
                venue.name,
                style = YonimdaText.SectionTitle,
                color = YonimdaColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (venue.isDemo) DemoPill()
            if (venue.ratingCount > 0) RatingPill(venue.rating, large = true)
        }
        SegmentedTabs(
            tabs = tabLabels,
            selected = selectedTab,
            onSelect = onSelectTab,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp),
        )
        HorizontalDivider(color = YonimdaColors.Border)
    }
}

/** Pinned "Yoʻnalish" + "Qoʻngʻiroq" bar. */
@Composable
private fun ActionBar(onRoute: () -> Unit, onCall: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().background(YonimdaColors.Surface)) {
        HorizontalDivider(color = YonimdaColors.Border)
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = stringResource(R.string.venue_direction),
                onClick = onRoute,
                icon = Icons.Outlined.NearMe,
                modifier = Modifier.weight(1.5f).height(52.dp),
            )
            SecondaryButton(
                text = stringResource(R.string.venue_call),
                onClick = { onCall?.invoke() },
                icon = Icons.Outlined.Call,
                enabled = onCall != null,
                modifier = Modifier.weight(1f).height(52.dp),
            )
        }
    }
}

internal fun Context.dial(phone: String): Boolean {
    val digits = phone.filter { it.isDigit() || it == '+' }
    return try {
        startActivity(Intent(Intent.ACTION_DIAL, "tel:$digits".toUri()))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun Context.shareVenue(venue: VenueDetail) {
    val text = getString(
        R.string.venue_share_text,
        venue.name,
        listOfNotNull(venue.address, venue.landmark).joinToString(" · "),
        venue.lat.toString(),
        venue.lng.toString(),
    )
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, venue.name)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        startActivity(Intent.createChooser(send, getString(R.string.venue_share)))
    } catch (_: ActivityNotFoundException) {
    }
}
