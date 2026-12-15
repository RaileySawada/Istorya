package com.example.data

import android.content.Context
import android.net.Uri

object HeritageVideos {
    fun assetPath(landmarkId: String): String? =
        landmarkId.takeIf { id -> HeritageCatalog.landmarks.any { it.id == id } }?.let { "heritage_videos/$it.mp4" }

    fun resolve(context: Context, landmarkId: String): Uri? {
        val path = assetPath(landmarkId) ?: return null
        val filename = path.substringAfterLast('/')
        return if (context.assets.list("heritage_videos")?.contains(filename) == true) Uri.parse("asset:///$path") else null
    }
}
