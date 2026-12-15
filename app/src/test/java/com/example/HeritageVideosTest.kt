package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.HeritageCatalog
import com.example.data.HeritageVideos
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HeritageVideosTest {
    @Test
    fun allLandmarks_mapToTheirOwnExactOfflineFilename() {
        val ids = listOf("paoay_church", "cape_bojeador", "bangui_windmills", "malacanang_north", "la_paz_dunes")
        assertEquals(ids.toSet(), HeritageCatalog.landmarks.map { it.id }.toSet())
        ids.forEach { assertEquals("heritage_videos/$it.mp4", HeritageVideos.assetPath(it)) }
        assertNull(HeritageVideos.assetPath("../paoay_church"))
        assertNull(HeritageVideos.assetPath("unknown"))
    }

    @Test
    fun availability_matchesBundledFilesWithoutFallingBackToAnotherSite() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = context.assets.list("heritage_videos").orEmpty()
        HeritageCatalog.landmarks.forEach {
            val uri = HeritageVideos.resolve(context, it.id)
            if ("${it.id}.mp4" in files) assertEquals("asset:///heritage_videos/${it.id}.mp4", uri.toString())
            else assertNull(uri)
        }
        assertNull(HeritageVideos.resolve(context, "unknown"))
    }
}
