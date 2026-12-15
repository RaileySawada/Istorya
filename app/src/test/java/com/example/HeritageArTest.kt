package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.example.data.HeritageArScenes
import com.example.model.ArPhase
import com.example.model.ArTrackingState
import com.example.model.MarkerGeometry
import com.example.util.ArMarkerTransform
import com.example.util.ArMeshProjection
import com.example.ui.components.SceneMesh
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.json.JSONObject
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeritageArTest {
    private val square = listOf(Offset(30f, 40f), Offset(130f, 40f), Offset(130f, 140f), Offset(30f, 140f))

    @Test
    fun paoayManifest_preservesPreparedArchitecture() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scene = HeritageArScenes.load(context).getValue("paoay_church")
        assertTrue(scene.illustrative)
        assertEquals(listOf("paoay_ground", "paoay_facade", "paoay_bell_tower", "paoay_buttress"), scene.parts.map { it.id })
        assertEquals(0.377571f, scene.parts.last().position.x, 0.000001f)
        assertEquals(0.7f, scene.parts.last().depth, 0.000001f)
    }

    @Test
    fun allSceneAssets_haveTransparentEdgesAndValidDepthMaps() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scenes = HeritageArScenes.load(context)
        assertEquals(5, scenes.size)
        assertEquals(19, scenes.values.sumOf { it.parts.size })
        scenes.values.forEach { scene ->
            scene.parts.forEach { part ->
                val image = requireNotNull(BitmapFactory.decodeResource(context.resources, part.drawableResId))
                assertTrue(part.id, image.hasAlpha())
                val pixels = IntArray(image.width * image.height)
                image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                assertTrue(part.id, pixels.any { it ushr 24 == 0 })
                assertTrue(part.id, pixels.any { it ushr 24 > 240 })
                part.depthMapResId?.let { resource ->
                    val depth = BitmapFactory.decodeResource(context.resources, resource)
                    assertEquals(image.width, depth.width)
                    assertEquals(image.height, depth.height)
                    val values = IntArray(depth.width * depth.height)
                    depth.getPixels(values, 0, depth.width, 0, 0, depth.width, depth.height)
                    assertTrue(values.all { ((it shr 16) and 255) == (it and 255) && ((it shr 8) and 255) == (it and 255) })
                    assertTrue(values.map { it and 255 }.distinct().size > 8)
                    depth.recycle()
                }
                image.recycle()
            }
        }
    }

    @Test
    fun manifest_rejectsInvalidSchemaAndCoordinates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val json = context.assets.open("ar/scenes.json").bufferedReader().use { it.readText() }
        for (invalid in listOf(json.replace("\"version\": 1", "\"version\": 9"),
            json.replace("0.6373864", "1000"), json.replace("ar_paoay_facade", "missing_sprite"),
            json.replace("\"animation\": \"none\"", "\"animation\": \"unknown\""))) {
            assertThrows(IllegalArgumentException::class.java) { HeritageArScenes.parse(invalid) }
        }
    }

    @Test
    fun markerValidation_rejectsDegenerateAndCrossedShapes() {
        assertTrue(ArMarkerTransform.valid(square))
        assertFalse(ArMarkerTransform.valid(listOf(square[0], square[2], square[1], square[3])))
        assertFalse(ArMarkerTransform.valid(List(4) { Offset.Zero }))
        assertFalse(ArMarkerTransform.valid(square.map { it.copy(x = Float.NaN) }))
        val projected = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        ArMarkerTransform.matrix(square)!!.mapPoints(projected)
        assertArrayEquals(floatArrayOf(30f, 40f, 130f, 40f, 130f, 140f, 30f, 140f), projected, 0.01f)
    }

    @Test
    fun markerSmoothing_reducesCornerNoiseAndStillFollowsMovement() {
        var filtered = square
        var rawError = 0f
        var filteredError = 0f
        repeat(40) { frame ->
            val noisy = square.mapIndexed { index, corner ->
                val sign = if ((frame + index) % 2 == 0) 1f else -1f
                corner + Offset(sign * 2f, -sign * 1.5f)
            }
            filtered = ArMarkerTransform.smooth(filtered, noisy, 100)
            rawError += noisy.indices.sumOf { (noisy[it] - square[it]).getDistanceSquared().toDouble() }.toFloat()
            filteredError += filtered.indices.sumOf { (filtered[it] - square[it]).getDistanceSquared().toDouble() }.toFloat()
            assertTrue(ArMarkerTransform.valid(filtered))
        }
        assertTrue(filteredError < rawError * 0.4f)
        repeat(10) { frame ->
            val moving = square.map { it + Offset((frame + 1) * 20f, 0f) }
            filtered = ArMarkerTransform.smooth(filtered, moving, 100)
        }
        assertTrue((filtered.first() - (square.first() + Offset(200f, 0f))).getDistance() < 12f)
        assertEquals(filtered, ArMarkerTransform.smooth(filtered, List(4) { Offset.Zero }, 100))
    }

    @Test
    fun projection_preservesPlanarAssemblyAndBoundsPerspective() {
        val projection = HeritageArScenes.loadViewpoints(ApplicationProvider.getApplicationContext()).projection
        val vertices = FloatArray(8)
        ArMeshProjection.project(1, 1, 1f, 1f, FloatArray(4), 0f, 0f, projection, vertices)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), vertices, 0.00001f)
        val clamped = FloatArray(8)
        ArMeshProjection.project(1, 1, 1f, 1f, FloatArray(4) { 0.1f }, 90f, -90f, projection, vertices)
        ArMeshProjection.project(1, 1, 1f, 1f, FloatArray(4) { 0.1f }, 30f, -15f, projection, clamped)
        assertArrayEquals(clamped, vertices, 0.00001f)
        assertThrows(IllegalArgumentException::class.java) {
            ArMeshProjection.project(1, 1, 1f, 1f, FloatArray(4) { Float.NaN }, 0f, 0f, projection, vertices)
        }
    }

    @Test
    fun allThirtyViewpoints_matchSuppliedProjectionFixtures() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scenes = HeritageArScenes.load(context)
        val views = HeritageArScenes.loadViewpoints(context)
        val root = listOf(File(".."), File(".")).first { File(it, "artwork/ar/view_projection_fixtures.json").isFile }
        val fixtures = JSONObject(File(root, "artwork/ar/view_projection_fixtures.json").readText()).getJSONArray("fixtures")
        assertEquals(30, fixtures.length())
        val configurations = mutableSetOf<String>()
        for (index in 0 until fixtures.length()) {
            val fixture = fixtures.getJSONObject(index)
            val scene = scenes.getValue(fixture.getString("landmarkId"))
            val view = views.presets.first { it.id == fixture.getString("viewpoint") }
            val progress = views.modes.getValue(fixture.getString("mode"))
            assertTrue(configurations.add("${scene.landmarkId}/${view.id}/$progress"))
            assertTrue(File(root, fixture.getString("preview")).isFile)
            val parts = fixture.getJSONArray("parts")
            assertEquals(scene.parts.size, parts.length())
            scene.parts.forEachIndexed { partIndex, part ->
                val expected = parts.getJSONObject(partIndex)
                assertEquals(part.id, expected.getString("id"))
                val assembled = views.assemblyDepthOverrides[part.id] ?: part.depth
                val depth = assembled + (part.depth - assembled) * progress
                val position = part.position + part.explodeOffset * progress
                val vertices = FloatArray(8)
                ArMeshProjection.project(1, 1, part.size.width, part.size.height, FloatArray(4) { depth },
                    view.yaw, view.pitch, views.projection, vertices,
                    position.x - part.size.width * part.pivot.x, position.y - part.size.height * part.pivot.y,
                    views.projection.center.x, views.projection.center.y, pivotX = part.size.width * part.pivot.x,
                    pivotY = part.size.height * part.pivot.y, zoom = view.zoom)
                val corners = expected.getJSONArray("quad")
                listOf(0, 1, 3, 2).forEachIndexed { corner, vertex ->
                    assertEquals("${scene.landmarkId}/${view.id}/$progress/${part.id}/x", corners.getJSONArray(corner).getDouble(0).toFloat(), vertices[vertex * 2], 0.000002f)
                    assertEquals("${scene.landmarkId}/${view.id}/$progress/${part.id}/y", corners.getJSONArray(corner).getDouble(1).toFloat(), vertices[vertex * 2 + 1], 0.000002f)
                }
            }
        }
    }

    @Test
    fun viewpointManifest_rejectsUnknownComponentsAndUnsafeRanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val json = context.assets.open("ar/viewpoints.json").bufferedReader().use { it.readText() }
        val ids = HeritageArScenes.load(context).values.flatMap { it.parts }.map { it.id }.toSet()
        for (invalid in listOf(json.replace("paoay_facade", "unknown_component"),
            json.replace("2.2", "0"), json.replace("\"version\": 1", "\"version\": 2"))) {
            assertThrows(IllegalArgumentException::class.java) { HeritageArScenes.parseViewpoints(invalid, ids) }
        }
    }

    @Test
    fun terrainDepth_keepsAssemblyEdgesAlignedWhileRetainingRelief() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val views = HeritageArScenes.loadViewpoints(context)
        val part = HeritageArScenes.load(context).getValue("la_paz_dunes").parts.last()
        val bitmap = BitmapFactory.decodeResource(context.resources, part.drawableResId)
        val depth = BitmapFactory.decodeResource(context.resources, requireNotNull(part.depthMapResId))
        val mesh = SceneMesh(part, bitmap, depth)
        try {
            val assembled = views.assemblyDepthOverrides.getValue(part.id)
            for (progress in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                mesh.updateDepth(assembled, progress)
                val expected = assembled + (part.depth - assembled) * progress
                for (row in 0..mesh.rows) for (column in 0..mesh.columns) {
                    if (row == 0 || row == mesh.rows || column == 0 || column == mesh.columns) {
                        assertEquals(expected, mesh.depth[row * (mesh.columns + 1) + column], 0.000001f)
                    }
                }
                assertTrue(mesh.depth.all { it.isFinite() && it in 0f..1f })
                assertTrue(mesh.depth.any { kotlin.math.abs(it - expected) > 0.0001f })
            }
        } finally {
            bitmap.recycle()
            depth.recycle()
        }
    }

    @Test
    fun rotorRotation_preservesAuthoredPivot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val views = HeritageArScenes.loadViewpoints(context)
        val part = HeritageArScenes.load(context).getValue("bangui_windmills").parts.first { it.animation == "rotate" }
        for (angle in listOf(0f, 90f, 180f, 270f, 360f)) {
            val vertices = FloatArray(8)
            ArMeshProjection.project(1, 1, part.size.width, part.size.height, FloatArray(4) { part.depth },
                0f, 0f, views.projection, vertices,
                part.position.x - part.size.width * part.pivot.x, part.position.y - part.size.height * part.pivot.y,
                views.projection.center.x, views.projection.center.y, angle,
                part.size.width * part.pivot.x, part.size.height * part.pivot.y)
            val pivotX = vertices[0] + (vertices[2] - vertices[0]) * part.pivot.x + (vertices[4] - vertices[0]) * part.pivot.y
            val pivotY = vertices[1] + (vertices[3] - vertices[1]) * part.pivot.x + (vertices[5] - vertices[1]) * part.pivot.y
            assertEquals(part.position.x, pivotX, 0.000001f)
            assertEquals(part.position.y, pivotY, 0.000001f)
        }
    }

    @Test
    fun tracking_requiresGeometryExpiresAndReacquiresSameTarget() {
        val confirming = ArTrackingState().recognize("paoay_church")
        assertEquals(ArPhase.CONFIRMING, confirming.phase)
        assertEquals(ArPhase.TARGET_LOST, confirming.confirm(1000).phase)
        assertEquals(confirming, confirming.updateMarker(MarkerGeometry("cape_bojeador", square, 1000)))
        val tracked = confirming.updateMarker(MarkerGeometry("paoay_church", square, 1000)).confirm(1200)
        assertEquals(ArPhase.TRACKING, tracked.phase)
        assertEquals(ArPhase.TRACKING, tracked.expire(1800).phase)
        assertEquals(ArPhase.TRACKING, tracked.expire(2500).phase)
        val lost = tracked.expire(2501)
        assertEquals(ArPhase.TARGET_LOST, lost.phase)
        assertNull(lost.marker)
        assertEquals(ArPhase.TRACKING, lost.updateMarker(MarkerGeometry("paoay_church", square, 2600)).phase)
        assertFalse(ArTrackingState().isFresh(1600))
    }
    @Test
    fun markerTracking_restoresDistanceZoomAndAvoidsProjectiveWarp() {
        val matrix = android.graphics.Matrix()
        fun project(edge: Float): FloatArray {
            val points = floatArrayOf(0f, 0f, edge, 0f, edge, edge, 0f, edge)
            assertTrue(ArMarkerTransform.trackingMatrix(points, 540f, 600f, matrix))
            return floatArrayOf(-0.8f, -0.8f, 1.8f, 1.8f, 0.5f, 0.5f).also { matrix.mapPoints(it) }
        }
        val far = project(100f)
        val near = project(300f)
        assertEquals((far[2] - far[0]) * 3f, near[2] - near[0], 0.01f)
        assertEquals(540f, near[4], 0.01f)
        assertEquals(600f, near[5], 0.01f)
        assertTrue(ArMarkerTransform.trackingMatrix(floatArrayOf(0f, 0f, 100f, 1f, 102f, 100f, -1f, 99f), 540f, 600f, matrix))
        val values = FloatArray(9)
        matrix.getValues(values)
        assertEquals(0f, values[android.graphics.Matrix.MPERSP_0], 0f)
        assertEquals(0f, values[android.graphics.Matrix.MPERSP_1], 0f)
        assertFalse(ArMarkerTransform.trackingMatrix(FloatArray(8), 540f, 600f, matrix))
    }
    @Test
    fun markerAnchor_followsScannedLocationThroughSideMovement() {
        val matrix = android.graphics.Matrix()
        val original = floatArrayOf(100f, 200f, 200f, 200f, 200f, 300f, 100f, 300f)
        assertTrue(ArMarkerTransform.trackingMatrix(original, matrix))
        val center = floatArrayOf(0.5f, 0.5f)
        matrix.mapPoints(center)
        assertArrayEquals(floatArrayOf(150f, 250f), center, 0.01f)
        val turned = floatArrayOf(140f, 210f, 230f, 220f, 228f, 320f, 138f, 310f)
        assertTrue(ArMarkerTransform.trackingMatrix(turned, matrix))
        val movedCenter = floatArrayOf(0.5f, 0.5f)
        matrix.mapPoints(movedCenter)
        assertArrayEquals(floatArrayOf(184f, 265f), movedCenter, 0.01f)
        var filtered = square
        repeat(30) { frame ->
            val noise = if (frame % 2 == 0) 0.7f else -0.7f
            filtered = ArMarkerTransform.smooth(filtered, square.map { it + Offset(noise, -noise) }, 66)
        }
        assertTrue((filtered.first() - square.first()).getDistance() < 0.1f)
    }

    @Test
    fun scanOrigin_startsAtScanCenterAndRetainsMarkerRelativeOffset() {
        val origin = com.example.util.ArScanOrigin()
        val matrix = android.graphics.Matrix()
        val marker = floatArrayOf(700f, 700f, 800f, 700f, 800f, 800f, 700f, 800f)
        ArMarkerTransform.trackingMatrix(marker, matrix)
        origin.apply(matrix, 500f, 400f)
        val center = floatArrayOf(0.5f, 0.5f)
        matrix.mapPoints(center)
        assertArrayEquals(floatArrayOf(500f, 400f), center, 0.01f)
        for (index in marker.indices step 2) marker[index] += 40f
        ArMarkerTransform.trackingMatrix(marker, matrix)
        origin.apply(matrix, 500f, 400f)
        center[0] = 0.5f
        center[1] = 0.5f
        matrix.mapPoints(center)
        assertArrayEquals(floatArrayOf(540f, 400f), center, 0.01f)
    }

    @Test
    fun uprightScene_preservesAnchorAndZoomWhenMarkerTurnsSideways() {
        val matrix = android.graphics.Matrix()
        assertTrue(ArMarkerTransform.trackingMatrix(floatArrayOf(200f, 100f, 200f, 300f, 0f, 300f, 0f, 100f), matrix))
        val center = floatArrayOf(0.5f, 0.5f)
        matrix.mapPoints(center)
        val values = FloatArray(9)
        ArMarkerTransform.keepUpright(matrix, values, FloatArray(2))
        val points = floatArrayOf(0.5f, 0.5f, 0f, 0f, 1f, 0f)
        matrix.mapPoints(points)
        assertEquals(center[0], points[0], 0.01f)
        assertEquals(center[1], points[1], 0.01f)
        assertEquals(200f, points[4] - points[2], 0.01f)
        assertEquals(points[3], points[5], 0.01f)
    }

}
