package com.example.util

import android.graphics.Matrix

class ArScanOrigin {
    private val inverse = Matrix()
    private val point = FloatArray(2)
    private var initialized = false

    fun apply(marker: Matrix, scanX: Float, scanY: Float) {
        if (!initialized) {
            if (!marker.invert(inverse)) return
            point[0] = scanX
            point[1] = scanY
            inverse.mapPoints(point)
            point[0] -= 0.5f
            point[1] -= 0.5f
            initialized = true
        }
        marker.preTranslate(point[0], point[1])
    }
}
