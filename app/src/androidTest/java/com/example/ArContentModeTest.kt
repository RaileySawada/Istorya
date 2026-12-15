package com.example

import android.net.Uri
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import java.io.File
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.HeritageCatalog
import com.example.data.HeritageVideos
import com.example.model.ArContentMode
import com.example.model.MarkerGeometry
import com.example.model.VideoPlaybackState
import com.example.ui.components.ArModeSelector
import com.example.ui.components.HeritageArMedia
import com.example.ui.components.HeritageArSceneState
import com.example.ui.components.HeritageVideoPlayer
import com.example.ui.components.rememberHeritageArScene
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ArContentModeTest {
    @get:Rule val compose = createComposeRule()

    private fun waitForDecodedVideo() {
        var ready = false
        compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeByFrame()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(androidx.media3.ui.PlayerView::class.java))
                .check { view, _ ->
                    val player = (view as androidx.media3.ui.PlayerView).player
                    ready = player != null && player.isPlaying && player.currentPosition > 300
                }
            ready
        }
    }

    @Test
    fun allFifteenCombinations_preserveExplorationAndHandleMissingVideos() {
        val index = mutableIntStateOf(0)
        val mode = mutableStateOf(ArContentMode.TWO_POINT_FIVE_D)
        lateinit var scene: HeritageArSceneState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                val landmark = HeritageCatalog.landmarks[index.intValue]
                scene = rememberHeritageArScene(landmark)
                val marker = MarkerGeometry(landmark.id, listOf(Offset(300f, 400f), Offset(400f, 400f), Offset(400f, 500f), Offset(300f, 500f)), 1000)
                Box(Modifier.fillMaxSize()) {
                    HeritageArMedia(landmark, mode.value, { mode.value = it }, marker, scene, true, Modifier.fillMaxSize())
                    ArModeSelector(mode.value, { mode.value = it }, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        HeritageCatalog.landmarks.forEachIndexed { siteIndex, landmark ->
            compose.runOnIdle { index.intValue = siteIndex }
            compose.waitUntil(20_000) { compose.mainClock.advanceTimeByFrame(); scene.loaded?.getOrNull()?.scene?.landmarkId == landmark.id }
            val loaded = compose.runOnIdle {
                scene.interruptView()
                scene.yaw = 12f
                scene.pitch = -4f
                scene.zoom = 1.7f
                scene.exploded = true
                scene.selectedId = scene.loaded!!.getOrThrow().meshes.first().part.id
                scene.loaded!!.getOrThrow()
            }
            ArContentMode.entries.forEach { selected ->
                compose.onNodeWithTag("ar_mode_${selected.name}").performClick()
                compose.mainClock.advanceTimeBy(500)
                compose.onNodeWithTag("ar_content_${selected.name}").assertIsDisplayed()
                if (selected == ArContentMode.VIDEO && HeritageVideos.resolve(context, landmark.id) != null) {
                    compose.waitUntil(10_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithTag("heritage_video_player").fetchSemanticsNodes().isNotEmpty() }
                    waitForDecodedVideo()
                    val bounds = compose.onNodeWithTag("heritage_video_player").fetchSemanticsNode().boundsInRoot
                    assertEquals(1.6f, bounds.width / bounds.height, 0.02f)
                    val directory = File(context.getExternalFilesDir(null), "video-validation").apply { mkdirs() }
                    compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
                        File(directory, "${landmark.id}_embedded.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        bitmap.recycle()
                    }
                }
                if (selected == ArContentMode.VIDEO && HeritageVideos.resolve(context, landmark.id) == null) {
                    compose.waitUntil(5000) { compose.onAllNodesWithTag("video_unavailable").fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag("video_unavailable").assertIsDisplayed()
                }
            }
            repeat(4) {
                compose.onNodeWithTag("ar_mode_IMAGE").performClick()
                compose.onNodeWithTag("ar_mode_VIDEO").performClick()
                compose.onNodeWithTag("ar_mode_TWO_POINT_FIVE_D").performClick()
            }
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle {
                assertSame(loaded, scene.loaded!!.getOrThrow())
                assertEquals(12f, scene.yaw, 0.001f)
                assertEquals(-4f, scene.pitch, 0.001f)
                assertEquals(1.7f, scene.zoom, 0.001f)
                assertTrue(scene.exploded)
                assertNotNull(scene.selectedId)
                assertNull(scene.viewpointId)
            }
        }
    }

    @Test
    fun unreadableVideo_showsRetryAndReleasesSavedStateOnExit() {
        val visible = mutableStateOf(true)
        var saved: VideoPlaybackState? = null
        var saveCount = 0
        compose.setContent {
            MaterialTheme {
                if (visible.value) HeritageVideoPlayer(Uri.parse("asset:///heritage_videos/not_present.mp4"),
                    VideoPlaybackState(1234, false, true), { saved = it; saveCount++ }, Modifier.fillMaxSize())
            }
        }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Video unavailable").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Video unavailable").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { assertNotNull(saved); assertTrue(saved!!.muted); assertTrue(saved!!.playWhenReady); assertEquals(1, saveCount) }
    }
    @Test
    fun embeddedVideoAndExistingControls_fitCurrentDeviceOrientation() {
        compose.setContent {
            MaterialTheme {
                val landmark = HeritageCatalog.landmarks.first()
                val scene = rememberHeritageArScene(landmark)
                Box(Modifier.fillMaxSize()) {
                    HeritageArMedia(landmark, ArContentMode.VIDEO, {}, null, scene, false,
                        Modifier.fillMaxSize())
                    com.example.ui.screens.ArFloatingOverlayScreen(
                        landmark.id, HeritageCatalog.landmarks, emptySet(), false, {}, {}, {}, {}, {}, {},
                        isLiveCamera = true, suppressNarration = true, dimBackground = false,
                        sceneControls = { ArModeSelector(ArContentMode.VIDEO, {}) })
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("heritage_video_player").fetchSemanticsNodes().isNotEmpty() }
        waitForDecodedVideo()
        val video = compose.onNodeWithTag("heritage_video_player").fetchSemanticsNode().boundsInRoot
        val panel = compose.onNodeWithTag("ar_scene_panel").fetchSemanticsNode().boundsInRoot
        assertTrue(video.width > 0 && video.height > 0)
        assertEquals(1.6f, video.width / video.height, 0.02f)
        assertFalse(video.overlaps(panel))
        compose.onNodeWithTag("ar_mode_VIDEO").assertIsDisplayed()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val orientation = if (root.width > root.height) "landscape" else "portrait"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "video-validation").apply { mkdirs() }
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            File(directory, "integrated_$orientation.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
