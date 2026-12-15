package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.R
import com.example.data.HeritageCatalog
import com.example.model.HeritageLandmark
import com.example.model.ArPhase
import com.example.model.ArTrackingState
import com.example.model.MarkerGeometry
import com.example.ui.components.IstoryaAsyncImage
import com.example.ui.components.PrintableHeritageCardsSheet
import com.example.ui.components.HeritageArScene
import com.example.ui.components.rememberHeritageArScene
import com.example.ui.theme.ArReticleCyan
import com.example.ui.theme.ArScrimDark
import com.example.ui.theme.OnArScrimLight
import com.example.ui.theme.OnSuccessWhite
import com.example.ui.theme.OutlineStone
import com.example.ui.theme.OutlineVariantWarm
import com.example.ui.theme.SuccessGreen
import com.example.util.ArDetectionChannel
import com.example.util.ArScannerBitfield
import com.example.util.BitwiseHeritageEngine
import com.example.util.CardDetectionEvent
import com.example.util.HybridHeritageCardAnalyzer
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.model.ArContentMode
import com.example.ui.components.ArModeSelector
import com.example.ui.components.HeritageArMedia
import com.example.util.ArMarkerTransform
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

@Composable
fun ArViewfinderScreen(
    landmarks: List<HeritageLandmark>,
    activeLandmarkId: String,
    onSelectLandmark: (String) -> Unit,
    onClose: () -> Unit,
    onOpenRender: (String) -> Unit,
    visitedPassportIds: Set<String>,
    onTogglePassport: (String) -> Unit,
    onOpenDossier: (String) -> Unit,
    onNavigateHere: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
    }
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose { if (previous != null) activity?.requestedOrientation = previous }
    }
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // 32-bit packed AR Scanner telemetry register (zero-allocation @JvmInline value class)
    val initialIdx = remember(landmarks, activeLandmarkId) {
        landmarks.indexOfFirst { it.id == activeLandmarkId }.coerceAtLeast(0)
    }
    var scannerBits by remember {
        mutableStateOf(
            ArScannerBitfield().withMatch(
                landmarkIndex = initialIdx,
                channel = ArDetectionChannel.NONE,
                hammingDist = 0,
                confidence = 0,
                locked = false
            )
        )
    }
    var liveDHash64 by remember {
        mutableLongStateOf(
            BitwiseHeritageEngine.LANDMARK_REFERENCE_DHASHES[activeLandmarkId] ?: 0L
        )
    }
    var showPrintableCardsSheet by remember { mutableStateOf(false) }
    var cameraControlRef by remember { mutableStateOf<Camera?>(null) }
    var tracking by remember { mutableStateOf(ArTrackingState()) }
    var scanSession by remember { mutableIntStateOf(0) }
    val recognizedLandmarkId = tracking.landmarkId
    var contentMode by rememberSaveable(recognizedLandmarkId) { mutableStateOf(ArContentMode.TWO_POINT_FIVE_D) }
    LaunchedEffect(contentMode == ArContentMode.VIDEO) {
        if (tracking.landmarkId != null) {
            scanSession++
            tracking = tracking.copy(marker = null, phase = if (tracking.phase == ArPhase.CONFIRMING) ArPhase.CONFIRMING else ArPhase.TARGET_LOST)
        }
    }
    val arOrientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation
    val arDisplayRotation = androidx.compose.ui.platform.LocalView.current.display?.rotation ?: 0
    LaunchedEffect(arOrientation, arDisplayRotation) {
        if (tracking.landmarkId != null) {
            tracking = tracking.copy(marker = null, phase = ArPhase.TARGET_LOST)
            scanSession++
        }
    }
    val isRenderingAr = tracking.phase == ArPhase.TRACKING || tracking.phase == ArPhase.TARGET_LOST
    val resetScanner = {
        scanSession++
        tracking = ArTrackingState()
        scannerBits = scannerBits.resetLock()
    }
    BackHandler(enabled = isRenderingAr) { resetScanner() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (!hasCameraPermission) resetScanner()
            } else if (event == Lifecycle.Event.ON_STOP && tracking.landmarkId != null) {
                if (tracking.phase == ArPhase.CONFIRMING) resetScanner() else {
                    tracking = tracking.copy(marker = null, phase = ArPhase.TARGET_LOST)
                    scanSession++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Zero-permission Android Photo Picker for scanning saved/downloaded card images
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            HybridHeritageCardAnalyzer.analyzePickedCardUri(
                context = context,
                uri = uri,
                fallbackLandmarkId = activeLandmarkId
            ) { event ->
                liveDHash64 = event.liveDHash64
                val matchedId = event.matchedLandmarkId ?: activeLandmarkId
                onSelectLandmark(matchedId)
                onOpenRender(matchedId)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(scannerBits.isTorchOn, cameraControlRef) {
        cameraControlRef?.cameraControl?.enableTorch(scannerBits.isTorchOn)
    }

    val activeLandmark = remember(landmarks, recognizedLandmarkId, activeLandmarkId, scannerBits.matchedLandmarkIndex) {
        landmarks.find { it.id == (recognizedLandmarkId ?: activeLandmarkId) }
            ?: landmarks.getOrElse(scannerBits.matchedLandmarkIndex) { landmarks.first() }
    }

    LaunchedEffect(scannerBits.isLocked, recognizedLandmarkId, scanSession) {
        val targetId = recognizedLandmarkId
        if (scannerBits.isLocked && targetId != null && tracking.phase == ArPhase.CONFIRMING) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val tone = if (!scannerBits.isMuted) {
                runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85) }.getOrNull()
            } else null
            try {
                tone?.startTone(ToneGenerator.TONE_PROP_ACK, 180)
                delay(1000L)
                if (scannerBits.isLocked && recognizedLandmarkId == targetId) {
                    tracking = tracking.confirm(SystemClock.elapsedRealtime())
                }
            } finally {
                tone?.release()
            }
        }
    }
    LaunchedEffect(scanSession, contentMode == ArContentMode.VIDEO) {
        if (contentMode == ArContentMode.VIDEO) return@LaunchedEffect
        while (true) {
            delay(80L)
            tracking = tracking.expire(SystemClock.elapsedRealtime())
        }
    }

    if (showPrintableCardsSheet) {
        PrintableHeritageCardsSheet(
            landmarks = landmarks,
            onDismiss = { showPrintableCardsSheet = false },
            onTestScanCard = { landmarkId ->
                showPrintableCardsSheet = false
                onSelectLandmark(landmarkId)
                onOpenRender(landmarkId)
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ArScrimDark)
    ) {
        // Live CameraX Preview + Hybrid Analyzer when granted & live mode active
        if (hasCameraPermission && !scannerBits.useSampleCardFeed && contentMode != ArContentMode.VIDEO) {
            CameraXHybridAnalyzerLayer(
                recognizedLandmarkIdProvider = { tracking.landmarkId },
                scanSessionProvider = { scanSession },
                onMarkerGeometry = { geometry ->
                    if (geometry.landmarkId == tracking.landmarkId &&
                        SystemClock.elapsedRealtime() - geometry.timestampMs in 0..ArTrackingState.TRACKING_GRACE_MS) {
                        val previous = tracking.marker
                        val corners = if (previous != null && previous.orientation == geometry.orientation && previous.displayRotation == geometry.displayRotation && geometry.timestampMs - previous.timestampMs in 1..ArTrackingState.TRACKING_GRACE_MS) {
                            ArMarkerTransform.smooth(previous.corners, geometry.corners, geometry.timestampMs - previous.timestampMs)
                        } else geometry.corners
                        tracking = tracking.updateMarker(geometry.copy(corners = corners))
                    }
                },
                onCameraReady = { cam -> cameraControlRef = cam },
                onTelemetryEvent = { event: CardDetectionEvent ->
                    if (event.scanSession != scanSession) return@CameraXHybridAnalyzerLayer
                    liveDHash64 = event.liveDHash64
                    val detectedLandmark = landmarks.firstOrNull { it.id == event.matchedLandmarkId }
                    if (detectedLandmark != null && !scannerBits.isLocked) {
                        tracking = tracking.recognize(detectedLandmark.id)
                        onSelectLandmark(detectedLandmark.id)
                        scannerBits = scannerBits.withMatch(
                            landmarkIndex = event.matchedLandmarkIndex,
                            channel = event.channel,
                            hammingDist = event.hammingDistance,
                            confidence = event.confidencePercent,
                            locked = true
                        )
                    } else if (!scannerBits.isLocked) {
                        scannerBits = scannerBits.withMatch(
                            landmarkIndex = event.matchedLandmarkIndex,
                            channel = ArDetectionChannel.NONE,
                            hammingDist = event.hammingDistance,
                            confidence = event.confidencePercent,
                            locked = false
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (scannerBits.useSampleCardFeed) {
            IstoryaAsyncImage(
                imageUrl = activeLandmark.heroImageUrl,
                drawableResId = activeLandmark.heroDrawableResId,
                contentDescription = "Sample landmark preview",
                modifier = Modifier.fillMaxSize()
            )
        }

        // Darkened ambient edges leaving crisp 75% center aperture
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ArScrimDark.copy(alpha = 0.78f),
                            Color.Transparent,
                            Color.Transparent,
                            ArScrimDark.copy(alpha = 0.86f)
                        )
                    )
                )
        )

        if (!isRenderingAr) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top HUD Row & Instructional Pill
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Simulate Lock / Reset Search Pill
                        Surface(
                            onClick = {
                                if (scannerBits.isLocked) {
                                    resetScanner()
                                } else {
                                    onOpenRender(activeLandmark.id)
                                }
                            },
                            shape = CircleShape,
                            color = ArScrimDark.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, OutlineStone),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ar_simulate_lock_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CenterFocusStrong,
                                    contentDescription = null,
                                    tint = ArReticleCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                text = if (scannerBits.isLocked) "Reset Search" else "Preview Card",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnArScrimLight
                                )
                            }
                        }

                        // Top Right HUD Controls: Photo Picker, Torch, Mute, Close
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = CircleShape,
                                color = ArScrimDark.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, OutlineStone),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ar_pick_card_photo_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoLibrary,
                                        contentDescription = "Scan card from photo library",
                                        tint = OnArScrimLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = { scannerBits = scannerBits.toggleTorch() },
                                shape = CircleShape,
                                color = if (scannerBits.isTorchOn) MaterialTheme.colorScheme.secondary else ArScrimDark.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, OutlineStone),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ar_torch_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (scannerBits.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                        contentDescription = "Toggle flashlight",
                                        tint = if (scannerBits.isTorchOn) MaterialTheme.colorScheme.onSecondary else OnArScrimLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = { scannerBits = scannerBits.toggleMute() },
                                shape = CircleShape,
                                color = ArScrimDark.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, OutlineStone),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ar_mute_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (scannerBits.isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                        contentDescription = "Mute or unmute narration",
                                        tint = OnArScrimLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = onClose,
                                shape = CircleShape,
                                color = ArScrimDark.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, OutlineStone),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ar_close_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close AR Viewfinder",
                                        tint = OnArScrimLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Floating Instructional Pill + Printable Cards Trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArScrimDark.copy(alpha = 0.82f),
                            border = BorderStroke(1.dp, OutlineStone.copy(alpha = 0.6f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier.weight(1f).clickable(enabled = !hasCameraPermission) {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        ) {
                            Text(
                                text = if (scannerBits.useSampleCardFeed) {
                                    "Sample Card Preview • Recognition paused"
                                } else if (hasCameraPermission) {
                                    "Auto-Scan: QR Seal • Printed Title OCR • 64-Bit dHash"
                                } else {
                                    "Camera permission required. Tap to allow, or enable Camera in app settings."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = OnArScrimLight,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        Surface(
                            onClick = { showPrintableCardsSheet = true },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            shadowElevation = 6.dp,
                            modifier = Modifier.testTag("ar_open_printable_cards_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Badge,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "5 Cards",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                // Center 3:2 Target Alignment Reticle
                Box(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ArTargetReticle(
                        isLocked = scannerBits.isLocked,
                        activeCardLabel = activeLandmark.cardCode,
                        detectionChannel = scannerBits.detectionChannel,
                        onTapReticle = {
                            if (scannerBits.isLocked) {
                                resetScanner()
                            } else {
                                onOpenRender(activeLandmark.id)
                            }
                        }
                    )
                }

                // Bottom Card Selector, Bitwise Telemetry & Tracking Footer
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Live Bitwise Telemetry Pill (64-bit dHash + XOR Hamming Distance + 32-bit Packed Register)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArScrimDark.copy(alpha = 0.82f),
                        border = BorderStroke(1.dp, ArReticleCyan.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Memory,
                                    contentDescription = null,
                                    tint = ArReticleCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "dHash64 ${BitwiseHeritageEngine.formatHex64(liveDHash64)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnArScrimLight
                                )
                            }
                            Text(
                                text = "XOR Δ=${scannerBits.hammingDistance}b • Reg ${scannerBits.toHex32()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ArReticleCyan
                            )
                        }
                    }

                    // Quick Marker Card Switcher (Offline Cached DB)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(landmarks, key = { it.id }) { item ->
                            val selected = item.id == activeLandmark.id
                            Surface(
                                onClick = {
                                    resetScanner()
                                    onSelectLandmark(item.id)
                                },
                                shape = CircleShape,
                                color = if (selected) ArReticleCyan else ArScrimDark.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, if (selected) ArReticleCyan else OutlineStone.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = item.cardCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) ArScrimDark else OnArScrimLight,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (hasCameraPermission) {
                            item {
                                Surface(
                                    onClick = {
                                        resetScanner()
                                        scannerBits = scannerBits.toggleSampleFeed()
                                    },
                                    shape = CircleShape,
                                    color = ArScrimDark.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, OutlineStone.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = if (scannerBits.useSampleCardFeed) "Use Live Camera" else "Sample Card Feed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OnArScrimLight,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Tracking Footer Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArScrimDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, OutlineStone.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Hybrid Engine: QR + OCR + 64-Bit dHash",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OnArScrimLight
                                )
                                Text(
                                    text = stringResource(R.string.ar_cards_cached),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OutlineVariantWarm
                                )
                            }

                            Button(
                                onClick = { onOpenRender(activeLandmark.id) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ar_open_render_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.ar_open_render),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
        if (isRenderingAr) {
            recognizedLandmarkId?.let { targetId ->
                val target = landmarks.first { it.id == targetId }
                val scene = rememberHeritageArScene(target)
                HeritageArMedia(target, contentMode, { contentMode = it }, tracking.marker, scene,
                    tracking.phase == ArPhase.TRACKING && tracking.isFresh(SystemClock.elapsedRealtime()),
                    Modifier.fillMaxSize())
                ArFloatingOverlayScreen(
                    landmarkId = targetId,
                    landmarks = landmarks,
                    visitedPassportIds = visitedPassportIds,
                    hasBottomBar = false,
                    onCycleLandmark = {},
                    onTogglePassport = onTogglePassport,
                    onOpenDossier = onOpenDossier,
                    onNavigateHere = onNavigateHere,
                    onReturnToViewfinder = resetScanner,
                    onCloseAr = resetScanner,
                    isLiveCamera = true,
                    trackingStatus = if (contentMode == ArContentMode.VIDEO) "Offline video" else if (tracking.phase == ArPhase.TRACKING) "QR tracking" else "Bring QR into view",
                    suppressNarration = contentMode == ArContentMode.VIDEO,
                    dimBackground = contentMode != ArContentMode.VIDEO,
                    sceneControls = {
                        ArModeSelector(contentMode, { contentMode = it })
                        if (contentMode == ArContentMode.TWO_POINT_FIVE_D && tracking.phase == ArPhase.TARGET_LOST) {
                            Text("Target lost. Bring the same QR marker back into view, or open an unanchored preview.")
                            androidx.compose.material3.TextButton(onClick = { onOpenRender(targetId) }) { Text("Unanchored preview") }
                        }
                        if (contentMode == ArContentMode.TWO_POINT_FIVE_D) {
                            HeritageArScene(target, tracking.marker, true, scene, controls = true)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ArTargetReticle(
    isLocked: Boolean,
    activeCardLabel: String,
    detectionChannel: ArDetectionChannel,
    onTapReticle: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanline")
    val scanProgress by infiniteTransition.animateFloat(
        initialValue = 0.04f,
        targetValue = 0.94f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanlineProgress"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 2f)
            .clickable(onClick = onTapReticle),
        contentAlignment = Alignment.Center
    ) {
        val boxHeightPx = constraints.maxHeight.toFloat()

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val dashEffect = if (isLocked) null else PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
            drawRoundRect(
                color = if (isLocked) SuccessGreen else ArReticleCyan.copy(alpha = 0.82f),
                style = Stroke(width = strokePx, pathEffect = dashEffect),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
            )

            // 4 Corner Brackets
            val bracketLen = 28.dp.toPx()
            val bracketWidth = 4.dp.toPx()
            val bracketColor = if (isLocked) SuccessGreen else ArReticleCyan
            val corners = listOf(
                Path().apply {
                    moveTo(0f, bracketLen)
                    lineTo(0f, 0f)
                    lineTo(bracketLen, 0f)
                },
                Path().apply {
                    moveTo(size.width - bracketLen, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, bracketLen)
                },
                Path().apply {
                    moveTo(0f, size.height - bracketLen)
                    lineTo(0f, size.height)
                    lineTo(bracketLen, size.height)
                },
                Path().apply {
                    moveTo(size.width - bracketLen, size.height)
                    lineTo(size.width, size.height)
                    lineTo(size.width, size.height - bracketLen)
                }
            )
            corners.forEach { path ->
                drawPath(
                    path = path,
                    color = bracketColor,
                    style = Stroke(width = bracketWidth, cap = StrokeCap.Round)
                )
            }
        }

        // Animated Pulse Scanning Line when Searching
        if (!isLocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (boxHeightPx * scanProgress).roundToInt()) }
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(2.5.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                ArReticleCyan,
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // Searching Indicator
        AnimatedVisibility(
            visible = !isLocked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ArScrimDark.copy(alpha = 0.82f),
                border = BorderStroke(1.dp, ArReticleCyan.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = ArReticleCyan,
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        text = stringResource(R.string.ar_looking_card),
                        style = MaterialTheme.typography.labelLarge,
                        color = OnArScrimLight
                    )
                }
            }
        }

        // Locked Indicator (Auto-opening AR Overlay after 1 second)
        AnimatedVisibility(
            visible = isLocked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SuccessGreen,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = OnSuccessWhite,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "$activeCardLabel Locked • ${detectionChannel.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = OnSuccessWhite
                        )
                    }
                    Text(
                        text = "Opening AR Overlay in 1s…",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSuccessWhite.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

@Composable
@androidx.annotation.OptIn(androidx.camera.view.TransformExperimental::class)
private fun CameraXHybridAnalyzerLayer(
    recognizedLandmarkIdProvider: () -> String?,
    scanSessionProvider: () -> Int,
    onMarkerGeometry: (MarkerGeometry) -> Unit,
    onCameraReady: (Camera?) -> Unit,
    onTelemetryEvent: (CardDetectionEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val currentTargetProvider by rememberUpdatedState(recognizedLandmarkIdProvider)
    val currentSessionProvider by rememberUpdatedState(scanSessionProvider)
    val currentMarkerCallback by rememberUpdatedState(onMarkerGeometry)
    val currentTelemetryCallback by rememberUpdatedState(onTelemetryEvent)
    val currentCameraCallback by rememberUpdatedState(onCameraReady)
    var cameraError by remember { mutableStateOf<String?>(null) }

    val cameraOrientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation
    val cameraRotation = androidx.compose.ui.platform.LocalView.current.display?.rotation ?: 0
    val previewView = remember(cameraOrientation, cameraRotation) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, cameraOrientation, cameraRotation) {
        val disposed = AtomicBoolean(false)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val analyzer = HybridHeritageCardAnalyzer(
            isLockedProvider = { disposed.get() },
            recognizedLandmarkIdProvider = { currentTargetProvider() },
            scanSessionProvider = { currentSessionProvider() },
            onMarkerFrame = { frame ->
                mainExecutor.execute {
                    if (!disposed.get() && frame.scanSession == currentSessionProvider() && frame.landmarkId == currentTargetProvider()) {
                        val output = previewView.outputTransform
                        if (output != null) {
                            val points = FloatArray(8) { i -> if (i % 2 == 0) frame.corners[i / 2].x else frame.corners[i / 2].y }
                            runCatching { CoordinateTransform(frame.sourceTransform, output).mapPoints(points) }
                                .onSuccess {
                                    val corners = (0..3).map { index -> androidx.compose.ui.geometry.Offset(points[index * 2], points[index * 2 + 1]) }
                                    if (ArMarkerTransform.valid(corners) && corners.all {
                                        it.x in -previewView.width.toFloat()..previewView.width * 2f &&
                                            it.y in -previewView.height.toFloat()..previewView.height * 2f
                                    }) currentMarkerCallback(MarkerGeometry(frame.landmarkId, corners, frame.timestampMs, cameraOrientation, cameraRotation))
                                }
                                .onFailure { cameraError = "Marker mapping unavailable. Reopen the scanner." }
                        }
                    }
                }
            },
            onTelemetryUpdate = { event ->
                mainExecutor.execute {
                    if (!disposed.get()) currentTelemetryCallback(event)
                }
            }
        )
        var boundProvider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build().also { it.setAnalyzer(analysisExecutor, analyzer) }
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed.get()) return@Runnable
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                boundProvider = cameraProvider
                previewView.doOnLayout {
                    if (!disposed.get()) {
                        runCatching {
                            val rotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
                            preview.targetRotation = rotation
                            imageAnalysis.targetRotation = rotation
                            val viewport = requireNotNull(previewView.viewPort)
                            val group = UseCaseGroup.Builder().setViewPort(viewport)
                                .addUseCase(preview).addUseCase(imageAnalysis).build()
                            val camera = cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, group)
                            currentCameraCallback(camera)
                        }.onFailure { cameraError = "Camera unavailable. Close the scanner and try again." }
                    }
                }
            }.onFailure { cameraError = "Camera unavailable. Close the scanner and try again." }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            disposed.set(true)
            imageAnalysis.clearAnalyzer()
            boundProvider?.unbind(preview, imageAnalysis)
            analyzer.close()
            analysisExecutor.shutdown()
            currentCameraCallback(null)
        }
    }

    androidx.compose.runtime.key(cameraOrientation, cameraRotation) {
        AndroidView(factory = { previewView }, modifier = modifier)
    }
    cameraError?.let { message ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(message, color = OnArScrimLight, modifier = Modifier.padding(24.dp))
        }
    }
}
