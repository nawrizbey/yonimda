package com.nauka.yonimda.feature.business

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.model.ScanOut
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import java.util.concurrent.Executors

@Composable
fun ScanScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: ScanViewModel = viewModel { ScanViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()

    when (val venues = state.venues) {
        is VenuesState.Ready -> ScannerContent(state, venues, vm, onBack)
        else -> {
            StatusBarIcons(darkIcons = false)
            Column(
                Modifier
                    .fillMaxSize()
                    .background(YonimdaColors.Surface2)
            ) {
                YonimdaTopBar(title = stringResource(R.string.business_scan_title), onBack = onBack)
                Box(Modifier.weight(1f)) {
                    when (venues) {
                        VenuesState.Loading -> LoadingState()
                        VenuesState.LoginRequired -> EmptyState(
                            icon = Icons.Outlined.Storefront,
                            title = stringResource(R.string.business_forbidden_title),
                            subtitle = stringResource(R.string.business_login_required),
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
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScannerContent(state: ScanUiState, venues: VenuesState.Ready, vm: ScanViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    StatusBarIcons(darkIcons = false)

    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamera = granted
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!hasCamera && !asked) permission.launch(Manifest.permission.CAMERA)
    }
    // Re-check after returning from the system settings.
    LifecycleResumeEffect(Unit) {
        hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCamera) {
            CameraPreview(
                onQr = vm::onQrDetected,
                modifier = Modifier.fillMaxSize(),
            )
            ViewfinderOverlay(checking = state.phase == ScanPhase.Checking)
        } else {
            CameraPermissionPrompt(
                asked = asked,
                onAllow = { permission.launch(Manifest.permission.CAMERA) },
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
            )
        }
        ScanTopBar(state, venues, onBack = onBack, onVenue = vm::selectVenue)
    }

    val phase = state.phase
    if (phase is ScanPhase.Valid || phase is ScanPhase.Failed) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = vm::scanAgain,
            sheetState = sheetState,
            containerColor = YonimdaColors.Surface,
        ) {
            ResultSheet(phase, onAgain = vm::scanAgain)
        }
    }
}

@Composable
private fun ScanTopBar(state: ScanUiState, venues: VenuesState.Ready, onBack: () -> Unit, onVenue: (Int) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val many = venues.venues.size > 1
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.45f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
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
                    .then(if (many) Modifier.clickable(role = Role.Button, onClickLabel = pickLabel) { menuOpen = true } else Modifier),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    stringResource(R.string.business_scan_title),
                    style = YonimdaText.ScreenTitle.copy(fontSize = 22.sp, lineHeight = 26.sp),
                    color = Color.White,
                    modifier = Modifier.semantics { heading() },
                )
                state.selectedName?.let { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.business_scan_for, name),
                            style = YonimdaText.Caption,
                            color = YonimdaColors.PrimarySoft2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (many) Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                venues.venues.forEach { v ->
                    DropdownMenuItem(
                        text = { Text(v.venue.name, style = YonimdaText.RowTitle) },
                        onClick = {
                            menuOpen = false
                            onVenue(v.venue.id)
                        },
                        trailingIcon = if (v.venue.id == state.selectedId) {
                            { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YonimdaColors.Primary) }
                        } else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewfinderOverlay(checking: Boolean) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(250.dp)
                .border(3.dp, Color.White, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checking) {
                Column(
                    Modifier
                        .background(Color.Black.copy(alpha = 0.6f), YonimdaShape.Large)
                        .padding(16.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Text(stringResource(R.string.business_scan_checking), style = YonimdaText.Label, color = Color.White)
                }
            }
        }
        Text(
            stringResource(R.string.business_scan_hint),
            style = YonimdaText.Label,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 20.dp, start = 32.dp, end = 32.dp)
                .background(Color.Black.copy(alpha = 0.45f), YonimdaShape.Medium)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun CameraPermissionPrompt(asked: Boolean, onAllow: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .background(YonimdaColors.PrimarySoft, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(30.dp))
        }
        Text(
            stringResource(R.string.business_camera_needed),
            style = YonimdaText.SectionTitle,
            color = YonimdaColors.Ink,
            textAlign = TextAlign.Center,
        )
        PrimaryButton(stringResource(R.string.business_camera_allow), onClick = onAllow, modifier = Modifier.fillMaxWidth())
        if (asked) {
            SecondaryButton(stringResource(R.string.business_camera_settings), onClick = onSettings, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** CameraX preview + ML Kit QR analysis. [onQr] is called on the main thread for every decoded QR. */
@Composable
private fun CameraPreview(onQr: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnQr by rememberUpdatedState(onQr)
    var failed by remember { mutableStateOf(false) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        )
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            try {
                val p = providerFuture.get()
                provider = p
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { a ->
                        a.setAnalyzer(executor, QrAnalyzer(scanner) { value -> mainExecutor.execute { currentOnQr(value) } })
                    }
                p.unbindAll()
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                failed = true
            }
        }, mainExecutor)
        onDispose {
            runCatching { provider?.unbindAll() }
            scanner.close()
            executor.shutdown()
        }
    }

    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        if (failed) {
            Text(
                stringResource(R.string.business_camera_error),
                style = YonimdaText.Label,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
            )
        }
    }
}

private class QrAnalyzer(
    private val scanner: BarcodeScanner,
    private val onQr: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: androidx.camera.core.ImageProxy) {
        val media = image.image
        if (media == null) {
            image.close()
            return
        }
        val input = InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees)
        scanner.process(input)
            .addOnSuccessListener { codes ->
                codes.firstNotNullOfOrNull { it.rawValue?.takeIf { v -> v.isNotBlank() } }?.let(onQr)
            }
            .addOnCompleteListener { image.close() }
    }
}

@Composable
private fun ResultSheet(phase: ScanPhase, onAgain: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (phase) {
            is ScanPhase.Valid -> ValidResult(phase.result)
            is ScanPhase.Failed -> FailedResult(phase.error)
            else -> Unit
        }
        PrimaryButton(
            text = stringResource(R.string.business_scan_again),
            onClick = onAgain,
            icon = Icons.Rounded.QrCodeScanner,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(52.dp),
        )
    }
}

@Composable
private fun ValidResult(r: ScanOut) {
    ResultIcon(Icons.Rounded.CheckCircle, YonimdaColors.Open, YonimdaColors.OpenSoft)
    Text(
        stringResource(R.string.business_scan_valid),
        style = YonimdaText.SectionTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
        color = YonimdaColors.Open,
        textAlign = TextAlign.Center,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(YonimdaColors.Primary, YonimdaShape.Medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(r.student.fullName, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val course = r.student.courseYear
            Text(
                if (course != null) stringResource(R.string.business_scan_uni_course, r.student.university, course) else r.student.university,
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val percent = r.percentOrNull
    val offer = r.offerText
    if (percent != null || offer != null) {
        val note = r.discountNote?.takeIf { it.isNotBlank() }
        Row(
            Modifier
                .height(30.dp)
                .background(YonimdaColors.Accent, YonimdaShape.Badge)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.Sell, contentDescription = null, tint = YonimdaColors.Ink, modifier = Modifier.size(16.dp))
            Text(
                when {
                    percent == null -> stringResource(R.string.business_scan_offer, offer.orEmpty())
                    note != null -> stringResource(R.string.business_scan_discount, percent, note)
                    else -> stringResource(R.string.business_scan_discount_short, percent)
                },
                style = YonimdaText.Badge.copy(fontSize = 17.sp, lineHeight = 20.sp),
                color = YonimdaColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
    r.discountHours?.takeIf { it.isNotBlank() }?.let { hours ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = YonimdaColors.Text2, modifier = Modifier.size(16.dp))
            Text(
                stringResource(R.string.business_scan_hours, hours.replace('-', '–')),
                style = YonimdaText.Secondary,
                color = YonimdaColors.Text2,
            )
        }
    }
}

@Composable
private fun FailedResult(error: ScanError) {
    val (title, text) = when (error) {
        ScanError.InvalidToken -> R.string.business_scan_invalid to R.string.business_scan_invalid_text
        ScanError.Expired -> R.string.business_scan_expired to R.string.business_scan_expired_text
        ScanError.Used -> R.string.business_scan_used to R.string.business_scan_used_text
        ScanError.NotVerified -> R.string.business_scan_not_verified to R.string.business_scan_not_verified_text
        ScanError.Other -> R.string.business_scan_error to R.string.business_scan_error_text
    }
    ResultIcon(Icons.Outlined.ErrorOutline, YonimdaColors.Closed, YonimdaColors.ClosedSoft)
    Text(
        stringResource(title),
        style = YonimdaText.SectionTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
        color = YonimdaColors.Closed,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(text),
        style = YonimdaText.Body,
        color = YonimdaColors.Text2,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ResultIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, bg: Color) {
    Box(
        Modifier
            .size(64.dp)
            .background(bg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(36.dp))
    }
}

