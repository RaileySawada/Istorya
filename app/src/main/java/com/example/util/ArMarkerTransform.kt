package com.example.util

import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

object ArMarkerTransform {
    fun valid(corners: List<Offset>, minimumArea: Float = 64f): Boolean {
        if (corners.size != 4 || corners.any { !it.x.isFinite() || !it.y.isFinite() }) return false
        var sign = 0f
        var twiceArea = 0f
        for (i in 0..3) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val c = corners[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 0.01f || (sign != 0f && sign * cross <= 0f)) return false
            sign = cross
            twiceArea += a.x * b.y - b.x * a.y
        }
        return abs(twiceArea) >= minimumArea * 2
    }

    fun matrix(corners: List<Offset>): Matrix? {
        if (!valid(corners)) return null
        val destination = FloatArray(8) { i -> if (i % 2 == 0) corners[i / 2].x else corners[i / 2].y }
        return Matrix().takeIf { it.setPolyToPoly(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), 0, destination, 0, 4) }
    }

    fun trackingMatrix(points: FloatArray, output: Matrix): Boolean {
        if (points.size != 8) return false
        val centerX = (points[0] + points[2] + points[4] + points[6]) / 4f
        val centerY = (points[1] + points[3] + points[5] + points[7]) / 4f
        return trackingMatrix(points, centerX, centerY, output)
    }

    fun trackingMatrix(points: FloatArray, centerX: Float, centerY: Float, output: Matrix): Boolean {
        if (points.size != 8 || points.any { !it.isFinite() }) return false
        val horizontalX = points[2] - points[0] + points[4] - points[6]
        val horizontalY = points[3] - points[1] + points[5] - points[7]
        val length = kotlin.math.hypot(horizontalX, horizontalY)
        if (length < 1f) return false
        var side = 0f
        for (index in 0..3) {
            val next = (index + 1) % 4
            side += kotlin.math.hypot(points[next * 2] - points[index * 2], points[next * 2 + 1] - points[index * 2 + 1]) / 4f
        }
        if (side < 1f) return false
        val cosine = horizontalX / length
        val sine = horizontalY / length
        output.setSinCos(sine, cosine)
        output.postScale(side, side)
        output.postTranslate(centerX - side * (cosine - sine) / 2f,
            centerY - side * (sine + cosine) / 2f)
        return true
    }

    fun keepUpright(matrix: Matrix, values: FloatArray, center: FloatArray) {
        matrix.getValues(values)
        val scale = kotlin.math.hypot(values[Matrix.MSCALE_X], values[Matrix.MSKEW_Y])
        center[0] = 0.5f
        center[1] = 0.5f
        matrix.mapPoints(center)
        matrix.setScale(scale, scale)
        matrix.postTranslate(center[0] - scale / 2f, center[1] - scale / 2f)
    }

    fun smooth(previous: List<Offset>, target: List<Offset>, elapsedMs: Long): List<Offset> {
        if (!valid(target)) return previous
        if (!valid(previous)) return target
        val previousCenter = previous.reduce { a, b -> a + b } / 4f
        val targetCenter = target.reduce { a, b -> a + b } / 4f
        val side = previous.indices.sumOf { (previous[(it + 1) % 4] - previous[it]).getDistance().toDouble() }.toFloat() / 4f
        val translation = (targetCenter - previousCenter).getDistance()
        val shapeChange = sqrt(previous.indices.sumOf {
            val delta = (target[it] - targetCenter) - (previous[it] - previousCenter)
            delta.getDistanceSquared().toDouble()
        }.toFloat() / 4f)
        fun alpha(change: Float, deadband: Float, slowMs: Float, fastMs: Float): Float {
            if (change <= deadband) return 0f
            val motion = (change / (side * 0.12f)).coerceIn(0f, 1f)
            val timeConstant = slowMs + (fastMs - slowMs) * motion
            return 1f - exp(-elapsedMs.coerceAtLeast(1).toFloat() / timeConstant)
        }
        val centerAlpha = alpha(translation, maxOf(0.5f, side * 0.01f), 160f, 50f)
        val shapeAlpha = alpha(shapeChange, maxOf(0.75f, side * 0.015f), 360f, 90f)
        val center = previousCenter + (targetCenter - previousCenter) * centerAlpha
        val blended = previous.indices.map {
            val previousShape = previous[it] - previousCenter
            val targetShape = target[it] - targetCenter
            center + previousShape + (targetShape - previousShape) * shapeAlpha
        }
        return if (valid(blended)) blended else target
    }
}
