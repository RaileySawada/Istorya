package com.example.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

data class ArPart(
    val id: String,
    val title: String,
    val highlightIndex: Int?,
    val drawableResId: Int,
    val position: Offset,
    val size: Size,
    val pivot: Offset,
    val depth: Float,
    val explodeOffset: Offset,
    val animation: String,
    val depthMapResId: Int?
)

data class ArScene(val landmarkId: String, val illustrative: Boolean, val parts: List<ArPart>)

data class ArProjection(
    val focalLength: Float,
    val depthScale: Float,
    val center: Offset,
    val nearDenominator: Float,
    val yawRange: ClosedFloatingPointRange<Float>,
    val pitchRange: ClosedFloatingPointRange<Float>,
    val zoomRange: ClosedFloatingPointRange<Float>
)

data class ArViewpoint(val id: String, val label: String, val yaw: Float, val pitch: Float, val zoom: Float)

data class ArViewpoints(
    val projection: ArProjection,
    val assemblyDepthOverrides: Map<String, Float>,
    val presets: List<ArViewpoint>,
    val modes: Map<String, Float>,
    val viewDurationMs: Int,
    val explodeDurationMs: Int,
    val resetDurationMs: Int
)

enum class ArPhase { SEARCHING, CONFIRMING, TRACKING, TARGET_LOST }

data class MarkerGeometry(val landmarkId: String, val corners: List<Offset>, val timestampMs: Long, val orientation: Int = 0, val displayRotation: Int = -1)

data class ArTrackingState(
    val phase: ArPhase = ArPhase.SEARCHING,
    val landmarkId: String? = null,
    val marker: MarkerGeometry? = null
) {
    fun recognize(id: String) = if (phase == ArPhase.SEARCHING) {
        copy(phase = ArPhase.CONFIRMING, landmarkId = id)
    } else this

    fun updateMarker(geometry: MarkerGeometry): ArTrackingState {
        if (landmarkId != geometry.landmarkId || geometry.timestampMs < (marker?.timestampMs ?: 0)) return this
        return copy(marker = geometry, phase = if (phase == ArPhase.CONFIRMING) phase else ArPhase.TRACKING)
    }

    fun confirm(now: Long) = copy(phase = if (isFresh(now)) ArPhase.TRACKING else ArPhase.TARGET_LOST)

    fun expire(now: Long) = if (phase == ArPhase.TRACKING && !isFresh(now)) {
        copy(phase = ArPhase.TARGET_LOST, marker = null)
    } else this

    fun isFresh(now: Long) = marker?.let { now - it.timestampMs in 0..TRACKING_GRACE_MS } ?: false

    companion object {
        const val TRACKING_GRACE_MS = 1500L
    }
}
