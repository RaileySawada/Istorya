package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.HeritageCatalog
import com.example.model.MarkerGeometry
import com.example.ui.components.HeritageArScene
import com.example.ui.components.HeritageArSceneState
import com.example.ui.components.rememberHeritageArScene
import com.example.ui.screens.ArFloatingOverlayScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class ArSceneLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scenePanelAndCallouts_fitAndRemainInteractive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        val edge = minOf(width, height) * 0.12f
        val landmark = HeritageCatalog.landmarks.first()
        val marker = MarkerGeometry(landmark.id, listOf(Offset(0f, 0f), Offset(edge, 0f), Offset(edge, edge), Offset(0f, edge)), 1000)
        lateinit var state: HeritageArSceneState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                state = rememberHeritageArScene(landmark)
                Box(Modifier.fillMaxSize()) {
                    HeritageArScene(landmark, marker, true, state, Modifier.fillMaxSize())
                    ArFloatingOverlayScreen(landmark.id, HeritageCatalog.landmarks, emptySet(), false,
                        {}, {}, {}, {}, {}, {}, isLiveCamera = true,
                        sceneControls = { HeritageArScene(landmark, marker, true, state, controls = true) })
                }
            }
        }
        compose.waitUntil(20_000) { compose.mainClock.advanceTimeByFrame(); state.loaded != null }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val meshes = compose.runOnIdle { state.loaded!!.getOrThrow().meshes }
        val target = compose.runOnIdle { meshes.first { !it.labelBounds.isEmpty } }
        val point = compose.runOnIdle { Offset(target.labelBounds.centerX(), target.labelBounds.centerY()) }
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput { down(point); up() }
        compose.runOnIdle { assertEquals(target.part.id, state.selectedId) }
        val panel = compose.onNodeWithTag("ar_scene_panel").fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        if (root.width > root.height) {
            assertTrue(panel.left > root.width / 2)
            compose.runOnIdle {
                meshes.filter { !it.labelBounds.isEmpty }.forEach { assertTrue(it.labelBounds.right < panel.left) }
            }
        }
        val directory = requireNotNull(context.getExternalFilesDir("ar-validation"))
        File(directory, if (root.width > root.height) "scene_landscape.png" else "scene_portrait.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
