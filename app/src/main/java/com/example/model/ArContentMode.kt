package com.example.model

enum class ArContentMode { IMAGE, TWO_POINT_FIVE_D, VIDEO }

data class VideoPlaybackState(val positionMs: Long = 0L, val playWhenReady: Boolean = true, val muted: Boolean = true)
