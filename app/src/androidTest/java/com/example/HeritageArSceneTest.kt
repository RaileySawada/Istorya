package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.HeritageCatalog
import com.example.model.MarkerGeometry
import com.example.ui.components.HeritageArScene
import com.example.ui.components.HeritageArSceneState
import com.example.ui.components.rememberHeritageArScene
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class HeritageArSceneTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun paoay_explodesSelectsReassemblesAndResets() {
        val landmark = HeritageCatalog.landmarks.first { it.id == "paoay_church" }
        lateinit var state: HeritageArSceneState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                state = rememberHeritageArScene(landmark)
                Column {
                    HeritageArScene(landmark, null, false, state, Modifier.fillMaxWidth().height(300.dp))
                    HeritageArScene(landmark, null, false, state, controls = true)
                }
            }
        }
        compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeByFrame()
            state.loaded != null
        }
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertTrue(state.loaded!!.isSuccess) }
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle { assertTrue(state.exploded) }
        val bellIndex = compose.runOnIdle {
            state.loaded!!.getOrThrow().scene.parts.indexOfFirst { it.id == "paoay_bell_tower" }
        }
        compose.onNodeWithTag("ar_parts").performScrollToIndex(bellIndex)
        compose.onNodeWithTag("ar_part_paoay_bell_tower").performClick()
        compose.runOnIdle { assertEquals("paoay_bell_tower", state.selectedId) }
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle { assertFalse(state.exploded); assertEquals("paoay_bell_tower", state.selectedId) }
        val point = compose.runOnIdle {
            val mesh = state.loaded!!.getOrThrow().meshes.first { it.part.id == "paoay_facade" }
            val center = Offset(mesh.bounds.centerX(), mesh.bounds.centerY())
            require(mesh.hit(center))
            center
        }
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput { click(point) }
        compose.runOnIdle { assertEquals("paoay_facade", state.selectedId) }
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput {
            down(point)
            moveTo(point + Offset(120f, 70f), 300)
            up()
        }
        compose.runOnIdle { assertTrue(state.yaw > 0); assertTrue(state.pitch < 0) }
        compose.onNodeWithText("Reset View").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertEquals(0f, state.yaw); assertEquals(1f, state.zoom); assertNull(state.selectedId) }
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(50)
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput {
            down(0, point - Offset(10f, 0f))
            down(1, point + Offset(10f, 0f))
            moveTo(0, point - Offset(45f, 0f), 300)
            moveTo(1, point + Offset(45f, 0f), 300)
            up(0)
            up(1)
        }
        compose.runOnIdle { assertTrue(state.zoom > 1f && state.zoom <= state.loaded!!.getOrThrow().viewpoints.projection.zoomRange.endInclusive); assertTrue(state.exploded) }
        compose.onNodeWithText("Reset View").performClick()
        compose.mainClock.advanceTimeBy(500)
        saveImage("paoay_assembled")
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(500)
        saveImage("paoay_exploded")
    }

    @Test
    fun allLandmarks_renderThirtyViewsAndPreserveExplorationAcrossMarkerUpdates() {
        val selected = mutableStateOf("cape_bojeador")
        val marker = mutableStateOf(MarkerGeometry("cape_bojeador", listOf(Offset(180f, 300f), Offset(280f, 300f), Offset(280f, 400f), Offset(180f, 400f)), 1000))
        lateinit var state: HeritageArSceneState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val landmark = HeritageCatalog.landmarks.first { it.id == selected.value }
            MaterialTheme {
                state = rememberHeritageArScene(landmark)
                Column {
                    HeritageArScene(landmark, marker.value, true, state, Modifier.fillMaxWidth().height(340.dp))
                    HeritageArScene(landmark, marker.value, true, state, controls = true)
                }
            }
        }
        var configurations = 0
        for (landmark in HeritageCatalog.landmarks) {
            compose.runOnIdle {
                selected.value = landmark.id
                marker.value = marker.value.copy(landmarkId = landmark.id)
            }
            compose.mainClock.advanceTimeBy(32)
            compose.waitUntil(20_000) {
                compose.mainClock.advanceTimeByFrame()
                state.loaded?.getOrNull()?.scene?.landmarkId == landmark.id
            }
            compose.mainClock.advanceTimeBy(400)
            val loaded = compose.runOnIdle { state.loaded!!.getOrThrow() }
            for (view in loaded.viewpoints.presets) {
                compose.onNodeWithTag("ar_view_${view.id}").performClick()
                compose.mainClock.advanceTimeBy(loaded.viewpoints.viewDurationMs.toLong() + 50)
                for (exploded in listOf(false, true)) {
                    compose.runOnIdle { state.exploded = exploded }
                    compose.mainClock.advanceTimeBy(loaded.viewpoints.explodeDurationMs.toLong() + 50)
                    compose.runOnIdle {
                        assertEquals(view.yaw, state.yaw, 0.001f)
                        assertEquals(view.pitch, state.pitch, 0.001f)
                        assertTrue(loaded.meshes.all { it.visible })
                        assertSame(loaded, state.loaded!!.getOrThrow())
                    }
                    saveImage("${landmark.id}_${view.id}_${if (exploded) "exploded" else "assembled"}")
                    configurations++
                }
            }
            compose.onNodeWithText("Reset View").performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle {
                assertTrue(state.loaded!!.getOrThrow().meshes.all { it.visible })
                state.yaw = 20f
                state.zoom = 1.3f
            }
            compose.onNodeWithTag("ar_explode").performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle { marker.value = marker.value.copy(landmarkId = landmark.id, corners = marker.value.corners.map { it + Offset(20f, 10f) }) }
            compose.mainClock.advanceTimeBy(100)
            compose.runOnIdle {
                assertEquals(20f, state.yaw)
                assertEquals(1.3f, state.zoom)
                assertTrue(state.exploded)
                if (landmark.id == "la_paz_dunes") assertEquals(81, state.loaded!!.getOrThrow().meshes.last().depth.size)
            }
            saveImage("${landmark.id}_exploded")
            compose.onNodeWithText("Reset View").performClick()
            compose.mainClock.advanceTimeBy(500)
        }
        assertEquals(30, configurations)
    }

    @Test
    fun transitions_canReverseCombineAndYieldToGestures() {
        val landmark = HeritageCatalog.landmarks.first { it.id == "paoay_church" }
        lateinit var state: HeritageArSceneState
        val visible = mutableStateOf(true)
        val marker = MarkerGeometry(landmark.id, listOf(Offset(180f, 300f), Offset(280f, 300f), Offset(280f, 400f), Offset(180f, 400f)), 1000)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                state = rememberHeritageArScene(landmark)
                Column {
                    HeritageArScene(landmark, if (visible.value) marker else null, true, state,
                        Modifier.fillMaxWidth().height(340.dp), isVisible = visible.value)
                    HeritageArScene(landmark, marker, true, state, controls = true)
                }
            }
        }
        compose.waitUntil(20_000) { compose.mainClock.advanceTimeByFrame(); state.loaded != null }
        compose.mainClock.advanceTimeBy(400)
        val loaded = compose.runOnIdle { state.loaded!!.getOrThrow() }
        compose.onNodeWithTag("ar_view_left").performClick()
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(100)
        val before = compose.runOnIdle { state.yaw.also { assertTrue(it < 0 && it > -30) } }
        compose.onNodeWithTag("ar_view_right").performClick()
        compose.runOnIdle {
            assertTrue(state.yaw > -30f && state.yaw < 0f)
            assertTrue(kotlin.math.abs(state.yaw - before) < 10f)
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("ar_part_paoay_facade").performClick()
        compose.onNodeWithTag("ar_explode").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(30f, state.yaw, 0.001f)
            assertFalse(state.exploded)
            assertEquals("paoay_facade", state.selectedId)
            assertSame(loaded, state.loaded!!.getOrThrow())
        }
        compose.onNodeWithTag("ar_view_left").performClick()
        compose.mainClock.advanceTimeBy(80)
        val point = compose.runOnIdle {
            loaded.meshes.last().let { Offset(it.bounds.centerX(), it.bounds.centerY()) }
        }
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput {
            down(point)
            moveTo(point + Offset(50f, 20f), 100)
            up()
        }
        val interrupted = compose.runOnIdle { state.yaw.also { assertNull(state.viewpointId) } }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle { assertEquals(interrupted, state.yaw, 0.001f) }
        compose.runOnIdle { visible.value = false }
        compose.mainClock.advanceTimeBy(250)
        compose.runOnIdle { visible.value = true }
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle { assertEquals(interrupted, state.yaw, 0.001f) }
        compose.onNodeWithTag("ar_view_front").performClick()
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithText("Reset View").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(0f, state.yaw, 0.001f)
            assertEquals(1f, state.zoom, 0.001f)
            assertNull(state.selectedId)
        }
    }

    @Test
    fun zoom_worksFromEmptyCanvasAndButtonsWithoutRotating() {
        val landmark = HeritageCatalog.landmarks.first { it.id == "paoay_church" }
        lateinit var state: HeritageArSceneState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                state = rememberHeritageArScene(landmark)
                Column {
                    HeritageArScene(landmark, null, false, state, Modifier.fillMaxWidth().height(300.dp))
                    HeritageArScene(landmark, null, false, state, controls = true)
                }
            }
        }
        compose.waitUntil(20_000) { compose.mainClock.advanceTimeByFrame(); state.loaded != null }
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("ar_zoom_in").performClick()
        compose.runOnIdle { assertTrue(state.zoom > 1f) }
        compose.onNodeWithTag("ar_zoom_out").performClick()
        compose.runOnIdle { assertEquals(1f, state.zoom, 0.001f) }
        compose.onNodeWithTag("ar_scene_canvas").performTouchInput {
            down(0, Offset(20f, 20f))
            down(1, Offset(80f, 20f))
            moveTo(0, Offset(5f, 20f), 200)
            moveTo(1, Offset(120f, 20f), 200)
            up(0)
            up(1)
        }
        compose.runOnIdle {
            assertTrue(state.zoom > 1f && state.zoom <= state.loaded!!.getOrThrow().viewpoints.projection.zoomRange.endInclusive)
            assertEquals(0f, state.yaw, 0.001f)
            assertEquals(0f, state.pitch, 0.001f)
        }
        repeat(12) { compose.onNodeWithTag("ar_zoom_in").performClick() }
        compose.runOnIdle {
            assertEquals(2.5f, state.zoom, 0.001f)
            assertEquals(0f, state.yaw, 0.001f)
            assertEquals(0f, state.pitch, 0.001f)
        }
    }

    private fun saveImage(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ar-validation"))
        File(directory, "$name.png").outputStream().use {
            compose.onNodeWithTag("ar_scene_canvas").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
