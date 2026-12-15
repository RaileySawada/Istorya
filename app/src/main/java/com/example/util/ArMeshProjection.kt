package com.example.util

import com.example.model.ArProjection
import kotlin.math.cos
import kotlin.math.sin

object ArMeshProjection {
    fun project(
        columns: Int, rows: Int, width: Float, height: Float, depth: FloatArray,
        yawDegrees: Float, pitchDegrees: Float, projection: ArProjection, output: FloatArray,
        left: Float = 0f, top: Float = 0f, centerX: Float = width / 2, centerY: Float = height / 2,
        rotationDegrees: Float = 0f, pivotX: Float = width / 2, pivotY: Float = height / 2,
        zoom: Float = 1f
    ) {
        require(columns > 0 && rows > 0 && width.isFinite() && width > 0 && height.isFinite() && height > 0)
        val focalLength = projection.focalLength
        require(focalLength.isFinite() && focalLength > 0 && yawDegrees.isFinite() && pitchDegrees.isFinite())
        require(left.isFinite() && top.isFinite() && centerX.isFinite() && centerY.isFinite())
        require(rotationDegrees.isFinite() && pivotX.isFinite() && pivotY.isFinite() && zoom.isFinite())
        val count = (columns + 1) * (rows + 1)
        require(depth.size >= count && output.size >= count * 2)
        for (i in 0 until count) require(depth[i].isFinite() && depth[i] in 0f..1f)
        val yaw = Math.toRadians(yawDegrees.coerceIn(projection.yawRange).toDouble())
        val pitch = Math.toRadians(pitchDegrees.coerceIn(projection.pitchRange).toDouble())
        val rotation = Math.toRadians(rotationDegrees.toDouble())
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        val cr = cos(rotation).toFloat()
        val sr = sin(rotation).toFloat()
        val boundedZoom = zoom.coerceIn(projection.zoomRange)
        var index = 0
        for (row in 0..rows) for (column in 0..columns) {
            val px = column.toFloat() / columns * width
            val py = row.toFloat() / rows * height
            val z = (depth[index] - 0.5f) * projection.depthScale
            val compensation = (focalLength - z) / focalLength
            val x = ((px - pivotX) * cr - (py - pivotY) * sr + pivotX + left - centerX) * compensation
            val y = ((px - pivotX) * sr + (py - pivotY) * cr + pivotY + top - centerY) * compensation
            val rx = x * cy + z * sy
            val rz = -x * sy + z * cy
            val ry = y * cp - rz * sp
            val finalZ = y * sp + rz * cp
            val perspective = focalLength / (focalLength - finalZ).coerceAtLeast(projection.nearDenominator) * boundedZoom
            output[index * 2] = rx * perspective + centerX
            output[index * 2 + 1] = ry * perspective + centerY
            index++
        }
    }
}
