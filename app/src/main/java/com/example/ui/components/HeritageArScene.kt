package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.HeritageArScenes
import com.example.model.ArTrackingState
import com.example.util.ArMarkerTransform
import com.example.model.ArPart
import com.example.model.ArScene
import com.example.model.ArViewpoint
import com.example.model.ArViewpoints
import com.example.model.HeritageLandmark
import com.example.model.MarkerGeometry
import com.example.util.ArMeshProjection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sin

internal class SceneMesh(val part: ArPart, val bitmap: Bitmap, depthMap: Bitmap?) {
    val labelBounds = RectF()
    private val labelSource = run {
        val step = (maxOf(bitmap.width, bitmap.height) / 96).coerceAtLeast(1)
        var sumX = 0f
        var sumY = 0f
        var count = 0
        for (y in 0 until bitmap.height step step) for (x in 0 until bitmap.width step step) {
            if (bitmap.getPixel(x, y) ushr 24 > 96) { sumX += x; sumY += y; count++ }
        }
        val center = if (count == 0) Offset(bitmap.width / 2f, bitmap.height / 2f) else Offset(sumX / count, sumY / count)
        var nearest = center
        var distance = Float.POSITIVE_INFINITY
        for (y in 0 until bitmap.height step step) for (x in 0 until bitmap.width step step) {
            val point = Offset(x.toFloat(), y.toFloat())
            val delta = (point - center).getDistanceSquared()
            if (bitmap.getPixel(x, y) ushr 24 > 96 && delta < distance) { nearest = point; distance = delta }
        }
        Offset(nearest.x / (bitmap.width - 1).coerceAtLeast(1), nearest.y / (bitmap.height - 1).coerceAtLeast(1))
    }

    fun labelPoint(): Offset {
        val x = labelSource.x * columns
        val y = labelSource.y * rows
        val column = x.toInt().coerceIn(0, columns - 1)
        val row = y.toInt().coerceIn(0, rows - 1)
        val u = x - column
        val v = y - row
        val top = (row * (columns + 1) + column) * 2
        val bottom = top + (columns + 1) * 2
        fun interpolate(axis: Int) = (vertices[top + axis] * (1 - u) + vertices[top + 2 + axis] * u) * (1 - v) +
            (vertices[bottom + axis] * (1 - u) + vertices[bottom + 2 + axis] * u) * v
        return Offset(interpolate(0), interpolate(1))
    }
    val columns = if (depthMap == null) 1 else 8
    val rows = columns
    val vertices = FloatArray((columns + 1) * (rows + 1) * 2)
    private val terrain = FloatArray(vertices.size / 2) { index ->
        depthMap?.let {
            val x = (index % (columns + 1) * (it.width - 1) / columns)
            val y = (index / (columns + 1) * (it.height - 1) / rows)
            val u = (index % (columns + 1)).toFloat() / columns
            val v = (index / (columns + 1)).toFloat() / rows
            if (u == 0f || u == 1f || v == 0f || v == 1f) 0f else {
                ((it.getPixel(x, y) and 255) / 255f - 0.5f) * 0.12f * sin(Math.PI * u).toFloat() * sin(Math.PI * v).toFloat()
            }
        } ?: 0f
    }
    val depth = FloatArray(terrain.size)
    val outline = Path()
    val bounds = RectF()
    var visible = false

    fun updateDepth(assembledDepth: Float, progress: Float) {
        val effective = assembledDepth + (part.depth - assembledDepth) * progress.coerceIn(0f, 1f)
        for (index in depth.indices) depth[index] = (effective + terrain[index]).coerceIn(0f, 1f)
    }

    fun hit(point: Offset): Boolean {
        if (!visible || !bounds.contains(point.x, point.y)) return false
        for (row in 0 until rows) for (column in 0 until columns) {
            val a = row * (columns + 1) + column
            val b = a + 1
            val c = a + columns + 1
            val d = c + 1
            if (triangleHit(point, a, b, c) || triangleHit(point, b, d, c)) return true
        }
        return false
    }

    fun validate(maximumCoordinate: Float): Boolean {
        for (value in vertices) if (!value.isFinite() || abs(value) > maximumCoordinate) return false
        var winding = 0f
        for (row in 0 until rows) for (column in 0 until columns) {
            val a = (row * (columns + 1) + column) * 2
            val b = a + 2
            val c = a + (columns + 1) * 2
            val d = c + 2
            val first = (vertices[b] - vertices[a]) * (vertices[c + 1] - vertices[a + 1]) -
                (vertices[b + 1] - vertices[a + 1]) * (vertices[c] - vertices[a])
            val second = (vertices[d] - vertices[b]) * (vertices[c + 1] - vertices[b + 1]) -
                (vertices[d + 1] - vertices[b + 1]) * (vertices[c] - vertices[b])
            if (abs(first) < 0.01f || first * second <= 0f || winding * first < 0f) return false
            winding = first
        }
        return true
    }

    private fun triangleHit(point: Offset, a: Int, b: Int, c: Int): Boolean {
        val ax = vertices[a * 2]; val ay = vertices[a * 2 + 1]
        val bx = vertices[b * 2]; val by = vertices[b * 2 + 1]
        val cx = vertices[c * 2]; val cy = vertices[c * 2 + 1]
        val denominator = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
        if (abs(denominator) < 0.001f) return false
        val u = ((by - cy) * (point.x - cx) + (cx - bx) * (point.y - cy)) / denominator
        val v = ((cy - ay) * (point.x - cx) + (ax - cx) * (point.y - cy)) / denominator
        val w = 1f - u - v
        if (u < 0 || v < 0 || w < 0) return false
        val sourceX = (u * (a % (columns + 1)) + v * (b % (columns + 1)) + w * (c % (columns + 1))) / columns
        val sourceY = (u * (a / (columns + 1)) + v * (b / (columns + 1)) + w * (c / (columns + 1))) / rows
        val pixel = bitmap.getPixel(
            (sourceX * (bitmap.width - 1)).toInt().coerceIn(0, bitmap.width - 1),
            (sourceY * (bitmap.height - 1)).toInt().coerceIn(0, bitmap.height - 1)
        )
        return pixel ushr 24 > 24
    }
}

internal data class LoadedArScene(val scene: ArScene, val meshes: List<SceneMesh>, val viewpoints: ArViewpoints)

class HeritageArSceneState {
    internal val scanOrigin = com.example.util.ArScanOrigin()
    internal var loaded by mutableStateOf<Result<LoadedArScene>?>(null)
    var yaw by mutableFloatStateOf(0f)
    var pitch by mutableFloatStateOf(0f)
    var zoom by mutableFloatStateOf(1f)
    var exploded by mutableStateOf(false)
    var selectedId by mutableStateOf<String?>(null)
    var credits by mutableStateOf(false)
    var viewpointId by mutableStateOf<String?>("front")
        private set
    private var viewJob: Job? = null
    internal var rotorDegrees = 0f

    fun interruptView() {
        viewJob?.cancel()
        viewpointId = null
    }

    fun moveTo(view: ArViewpoint, durationMs: Int, scope: CoroutineScope) {
        viewJob?.cancel()
        viewpointId = view.id
        val startYaw = yaw
        val startPitch = pitch
        val startZoom = zoom
        viewJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(durationMs, easing = FastOutSlowInEasing)) { progress, _ ->
                yaw = startYaw + (view.yaw - startYaw) * progress
                pitch = startPitch + (view.pitch - startPitch) * progress
                zoom = startZoom + (view.zoom - startZoom) * progress
            }
        }
    }

    fun resetView(scope: CoroutineScope) {
        val config = loaded?.getOrNull()?.viewpoints ?: return
        selectedId = null
        exploded = false
        moveTo(config.presets.first { it.id == "front" }, config.resetDurationMs, scope)
    }
}

@Composable
fun rememberHeritageArScene(landmark: HeritageLandmark): HeritageArSceneState {
    val context = LocalContext.current
    val state = remember(landmark.id) { HeritageArSceneState() }
    val loaded by produceState<Result<LoadedArScene>?>(null, landmark.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val scene = requireNotNull(HeritageArScenes.load(context)[landmark.id])
                val meshes = scene.parts.map { part ->
                    val options = BitmapFactory.Options().apply { inScaled = false }
                    val bitmap = requireNotNull(BitmapFactory.decodeResource(context.resources, part.drawableResId, options))
                    require(bitmap.hasAlpha()) { "AR component must have transparency: ${part.id}" }
                    val depth = part.depthMapResId?.let { BitmapFactory.decodeResource(context.resources, it, options) }
                    if (part.depthMapResId != null) {
                        requireNotNull(depth)
                        require(depth.width == bitmap.width && depth.height == bitmap.height)
                    }
                    SceneMesh(part, bitmap, depth).also { depth?.recycle() }
                }
                LoadedArScene(scene, meshes, HeritageArScenes.loadViewpoints(context))
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(loaded) { state.loaded = loaded }
    return state
}

@Composable
fun HeritageArScene(
    landmark: HeritageLandmark,
    marker: MarkerGeometry?,
    isTracked: Boolean,
    state: HeritageArSceneState,
    modifier: Modifier = Modifier,
    controls: Boolean = false,
    isVisible: Boolean = true
) {
    val sceneOrientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation
    val sceneDisplayRotation = androidx.compose.ui.platform.LocalView.current.display?.rotation ?: 0
    val loaded = state.loaded
    val config = loaded?.getOrNull()?.viewpoints
    val meshes = loaded?.getOrNull()?.meshes
    val scope = rememberCoroutineScope()
    if (controls) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Explore the landmark", style = MaterialTheme.typography.titleMedium)
                    Text("Drag to rotate / Pinch to zoom", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { state.credits = true }) { Text("Credits") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { state.exploded = !state.exploded }, modifier = Modifier.testTag("ar_explode")) {
                    Text(if (state.exploded) "Assemble" else "Explode")
                }
                TextButton(onClick = { state.resetView(scope) }) { Text("Reset View") }
            }
            config?.let { views ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Zoom", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                state.interruptView()
                                state.zoom = (state.zoom / 1.15f).coerceIn(views.projection.zoomRange)
                            }, modifier = Modifier.testTag("ar_zoom_out")) {
                                Icon(Icons.Filled.Remove, contentDescription = "Zoom out", modifier = Modifier.size(20.dp))
                            }
                            Text("${(state.zoom * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                            IconButton(onClick = {
                                state.interruptView()
                                state.zoom = (state.zoom * 1.15f).coerceIn(views.projection.zoomRange)
                            }, modifier = Modifier.testTag("ar_zoom_in")) {
                                Icon(Icons.Filled.Add, contentDescription = "Zoom in", modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(views.presets, key = { it.id }) { view ->
                        FilterChip(selected = state.viewpointId == view.id,
                            onClick = { state.moveTo(view, views.viewDurationMs, scope) },
                            modifier = Modifier.testTag("ar_view_${view.id}"), label = { Text(view.label) })
                    }
                }
            }
            meshes?.let { parts ->
                Text("Landmark components", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("ar_parts")) {
                    items(parts, key = { it.part.id }) { mesh ->
                        FilterChip(selected = state.selectedId == mesh.part.id, onClick = { state.selectedId = mesh.part.id },
                            modifier = Modifier.testTag("ar_part_${mesh.part.id}"), label = { Text(mesh.part.title) })
                    }
                }
                parts.find { it.part.id == state.selectedId }?.part?.let { part ->
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(part.title, style = MaterialTheme.typography.titleSmall)
                            Text(part.highlightIndex?.let { landmark.structuralHighlights[it].description }
                                ?: landmark.spatialSummary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            loaded?.exceptionOrNull()?.let { Text("Scene unavailable: ${it.message}", color = MaterialTheme.colorScheme.error) }
        }
    } else if (meshes != null && config != null) {
        val explode = animateFloatAsState(
            config.modes.getValue(if (state.exploded) "exploded" else "assembled"),
            tween(config.explodeDurationMs, easing = FastOutSlowInEasing), label = "scene_explode"
        )
        var retainedMarker by remember(landmark.id, sceneOrientation, sceneDisplayRotation) { mutableStateOf<MarkerGeometry?>(null) }
        val currentMarker = marker?.takeIf { (it.orientation == 0 || it.orientation == sceneOrientation) &&
            (it.displayRotation == -1 || it.displayRotation == sceneDisplayRotation) }
        val visible = isVisible && (!isTracked || currentMarker?.landmarkId == landmark.id)
        SideEffect { if (visible && currentMarker != null) retainedMarker = currentMarker }
        val appearance = remember { Animatable(0f) }
        LaunchedEffect(visible) {
            appearance.animateTo(if (visible) 1f else 0f, tween(if (isTracked) { if (visible) 250 else 200 } else 300))
            if (!visible) retainedMarker = null
        }
        val selection = remember { Animatable(0f) }
        LaunchedEffect(state.selectedId) {
            selection.snapTo(0f)
            if (state.selectedId != null) selection.animateTo(1f, tween(180))
        }
        val rotorStart = remember(visible) { state.rotorDegrees }
        val rotor = if (visible && meshes.any { it.part.animation == "rotate" }) {
            rememberInfiniteTransition(label = "scene_motion").animateFloat(
                rotorStart, rotorStart + 360f, infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "rotor"
            )
        } else null
        val anchor = remember { Matrix() }
        val scanOrigin = state.scanOrigin
        val labelText = remember { android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE } }
        val labelBackground = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val labelLine = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; strokeWidth = 2f } }
        val anchorMarker = currentMarker?.takeIf { it.landmarkId == landmark.id } ?: retainedMarker
        val displayCorners = remember(sceneOrientation, sceneDisplayRotation) { List(4) { Animatable(Offset.Zero, Offset.VectorConverter) } }
        var displayTimestamp by remember(sceneOrientation, sceneDisplayRotation) { mutableLongStateOf(0L) }
        var hasDisplayMarker by remember(sceneOrientation, sceneDisplayRotation) { mutableStateOf(false) }
        LaunchedEffect(anchorMarker) {
            val geometry = anchorMarker
            if (geometry == null) {
                hasDisplayMarker = false
                return@LaunchedEffect
            }
            val initialize = !hasDisplayMarker || geometry.timestampMs - displayTimestamp > ArTrackingState.TRACKING_GRACE_MS
            displayTimestamp = geometry.timestampMs
            if (initialize) {
                displayCorners.forEachIndexed { index, corner -> corner.snapTo(geometry.corners[index]) }
                hasDisplayMarker = true
            } else {
                coroutineScope {
                    displayCorners.forEachIndexed { index, corner ->
                        launch { corner.animateTo(geometry.corners[index], tween(70, easing = LinearEasing)) }
                    }
                }
            }
        }
        val markerPoints = remember { FloatArray(8) }
        val anchorValues = remember { FloatArray(9) }
        val anchorPoint = remember { FloatArray(2) }
        val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        val highlight = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.CYAN; style = Paint.Style.STROKE; strokeWidth = 3f } }
        Canvas(modifier = modifier.testTag("ar_scene_canvas").graphicsLayer { alpha = appearance.value }
            .pointerInput(landmark.id, meshes, visible) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!visible) return@awaitEachGesture
                val hit = meshes.firstOrNull { it.labelBounds.contains(down.position.x, down.position.y) }
                    ?: meshes.asReversed().firstOrNull { it.hit(down.position) }
                var moved = false
                var multiplePointers = false
                var accumulatedPan = Offset.Zero
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.isConsumed }) break
                    val pinching = event.changes.count { it.pressed } >= 2
                    multiplePointers = multiplePointers || pinching
                    val pan = event.calculatePan()
                    val zoomChange = event.calculateZoom()
                    if (pinching) {
                        if (abs(zoomChange - 1f) > 0.001f) {
                            state.interruptView()
                            moved = true
                            state.zoom = (state.zoom * zoomChange).coerceIn(config.projection.zoomRange)
                        }
                        event.changes.forEach { it.consume() }
                    } else if (!multiplePointers && hit != null) {
                        accumulatedPan += pan
                        if (moved || accumulatedPan.getDistance() > viewConfiguration.touchSlop) {
                            state.interruptView()
                            val movement = if (moved) pan else accumulatedPan *
                                (1f - viewConfiguration.touchSlop / accumulatedPan.getDistance())
                            moved = true
                            val sensitivity = 55f / size.width.coerceAtLeast(1)
                            state.yaw = (state.yaw + movement.x * sensitivity).coerceIn(config.projection.yawRange)
                            state.pitch = (state.pitch - movement.y * sensitivity).coerceIn(config.projection.pitchRange)
                            event.changes.forEach { it.consume() }
                        }
                    }
                } while (event.changes.any { it.pressed })
                if (!moved && !multiplePointers && hit != null) state.selectedId = hit.part.id
            }
        }) {
            if (appearance.value == 0f) return@Canvas
            if (isTracked) {
                if (!hasDisplayMarker) return@Canvas
                displayCorners.forEachIndexed { index, corner ->
                    markerPoints[index * 2] = corner.value.x
                    markerPoints[index * 2 + 1] = corner.value.y
                }
                if (!ArMarkerTransform.trackingMatrix(markerPoints, anchor)) return@Canvas
                val sceneWidth = if (size.width > size.height) (size.width - 336.dp.toPx()).coerceAtLeast(size.width * 0.45f) else size.width
                scanOrigin.apply(anchor, sceneWidth / 2f, size.height / 2f)
                ArMarkerTransform.keepUpright(anchor, anchorValues, anchorPoint)
            } else {
                val side = minOf(size.width, size.height)
                anchor.setValues(floatArrayOf(side, 0f, (size.width - side) / 2, 0f, side, (size.height - side) / 2, 0f, 0f, 1f))
            }
            val canvas = drawContext.canvas.nativeCanvas
            meshes.forEach { mesh ->
                val part = mesh.part
                val position = part.position + part.explodeOffset * explode.value
                val rotation = if (part.animation == "rotate") {
                    rotor?.value?.also { state.rotorDegrees = it } ?: state.rotorDegrees
                } else 0f
                mesh.updateDepth(config.assemblyDepthOverrides[part.id] ?: part.depth, explode.value)
                ArMeshProjection.project(
                    mesh.columns, mesh.rows, part.size.width, part.size.height, mesh.depth,
                    state.yaw, state.pitch, config.projection, mesh.vertices,
                    position.x - part.size.width * part.pivot.x,
                    position.y - part.size.height * part.pivot.y, config.projection.center.x, config.projection.center.y,
                    rotation, part.size.width * part.pivot.x, part.size.height * part.pivot.y, state.zoom
                )
                for (i in mesh.vertices.indices step 2) {
                    val x = mesh.vertices[i]
                    val y = mesh.vertices[i + 1]
                    mesh.vertices[i] = if (isTracked) x * 2.6f - 0.8f else x
                    mesh.vertices[i + 1] = if (isTracked) y * 2.6f - 0.8f else y
                }
                anchor.mapPoints(mesh.vertices)
                mesh.visible = mesh.validate(maxOf(size.width, size.height) * 8)
                if (mesh.visible) {
                    mesh.outline.rewind()
                    mesh.bounds.set(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
                    for (i in mesh.vertices.indices step 2) {
                        val x = mesh.vertices[i]; val y = mesh.vertices[i + 1]
                        mesh.bounds.left = minOf(mesh.bounds.left, x); mesh.bounds.top = minOf(mesh.bounds.top, y)
                        mesh.bounds.right = maxOf(mesh.bounds.right, x); mesh.bounds.bottom = maxOf(mesh.bounds.bottom, y)
                    }
                    canvas.drawBitmapMesh(mesh.bitmap, mesh.columns, mesh.rows, mesh.vertices, 0, null, 0, paint)
                    if (state.selectedId == part.id) {
                        highlight.alpha = (selection.value * 255).toInt()
                        val last = mesh.columns
                        val bottom = mesh.rows * (mesh.columns + 1)
                        mesh.outline.moveTo(mesh.vertices[0], mesh.vertices[1])
                        mesh.outline.lineTo(mesh.vertices[last * 2], mesh.vertices[last * 2 + 1])
                        mesh.outline.lineTo(mesh.vertices[(bottom + last) * 2], mesh.vertices[(bottom + last) * 2 + 1])
                        mesh.outline.lineTo(mesh.vertices[bottom * 2], mesh.vertices[bottom * 2 + 1])
                        mesh.outline.close()
                        canvas.drawPath(mesh.outline, highlight)
                    }
                }
            }
            val landscape = isTracked && size.width > size.height
            val sceneWidth = if (landscape) (size.width - 336.dp.toPx()).coerceAtLeast(size.width * 0.45f) else size.width
            val labelHeight = 44.dp.toPx()
            val margin = 12.dp.toPx()
            val labelWidth = minOf(140.dp.toPx(), sceneWidth * 0.32f)
            val top = minOf(80.dp.toPx(), size.height * 0.18f)
            val bottom = (size.height - if (isTracked && !landscape) 290.dp.toPx() else margin).coerceAtLeast(top + labelHeight)
            labelText.textSize = 11.sp.toPx()
            meshes.forEach { it.labelBounds.setEmpty() }
            val ordered = meshes.filter { it.visible }.sortedBy { it.labelPoint().x }
            val leftCount = (ordered.size + 1) / 2
            for (bank in 0..1) {
                val leftSide = bank == 0
                val parts = (if (leftSide) ordered.take(leftCount) else ordered.drop(leftCount)).sortedBy { it.labelPoint().y }
                val gap = 8.dp.toPx()
                val height = minOf(labelHeight, (bottom - top - gap * (parts.size - 1).coerceAtLeast(0)) / parts.size.coerceAtLeast(1)).coerceAtLeast(18.dp.toPx())
                val groupHeight = height * parts.size + gap * (parts.size - 1).coerceAtLeast(0)
                val desiredCenter = if (parts.isEmpty()) top else parts.sumOf { it.labelPoint().y.toDouble() }.toFloat() / parts.size
                val startY = (desiredCenter - groupHeight / 2).coerceIn(top, (bottom - groupHeight).coerceAtLeast(top))
                parts.forEachIndexed { index, mesh ->
                    val x = if (leftSide) margin else sceneWidth - margin - labelWidth
                    val y = startY + index * (height + gap)
                    mesh.labelBounds.set(x, y, x + labelWidth, y + height)
                    labelBackground.color = if (state.selectedId == mesh.part.id) android.graphics.Color.rgb(184, 74, 57)
                        else android.graphics.Color.argb(230, 30, 27, 24)
                    val target = mesh.labelPoint()
                    if (target.x !in 0f..sceneWidth || target.y !in 0f..size.height) {
                        mesh.labelBounds.setEmpty()
                        return@forEachIndexed
                    }
                    val lineX = target.x.coerceIn(x, x + labelWidth)
                    val lineY = target.y.coerceIn(y, y + height)
                    canvas.drawLine(lineX, lineY, target.x, target.y, labelLine)
                    canvas.drawCircle(target.x, target.y, 3.dp.toPx(), labelLine)
                    canvas.drawRoundRect(mesh.labelBounds, 8.dp.toPx(), 8.dp.toPx(), labelBackground)
                    val available = labelWidth - 16.dp.toPx()
                    val count = labelText.breakText(mesh.part.title, true, available, null)
                    val split = if (count < mesh.part.title.length) mesh.part.title.lastIndexOf(' ', count).takeIf { it > 0 } ?: count else count
                    val first = mesh.part.title.take(split)
                    val second = mesh.part.title.drop(split).trim()
                    val baseline = y + height / 2 - (labelText.ascent() + labelText.descent()) / 2
                    if (second.isEmpty() || height < 36.dp.toPx()) {
                        val title = android.text.TextUtils.ellipsize(mesh.part.title, labelText, available, android.text.TextUtils.TruncateAt.END).toString()
                        canvas.drawText(title, x + 8.dp.toPx(), baseline, labelText)
                    } else {
                        canvas.drawText(first, x + 8.dp.toPx(), baseline - 7.sp.toPx(), labelText)
                        val rest = android.text.TextUtils.ellipsize(second, labelText, available, android.text.TextUtils.TruncateAt.END).toString()
                        canvas.drawText(rest, x + 8.dp.toPx(), baseline + 7.sp.toPx(), labelText)
                    }
                }
            }
        }
    }
    if (state.credits && controls) {
        AlertDialog(
            onDismissRequest = { state.credits = false },
            title = { Text(stringResource(R.string.ar_credits_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.ar_credits_created_by), style = MaterialTheme.typography.labelMedium)
                            Text(stringResource(R.string.ar_credits_group), style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    Text(stringResource(R.string.ar_credits_description), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = { state.credits = false }) { Text(stringResource(R.string.ar_credits_close)) } }
        )
    }
}
