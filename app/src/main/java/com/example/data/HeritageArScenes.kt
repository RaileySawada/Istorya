package com.example.data

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.example.R
import com.example.model.ArPart
import com.example.model.ArScene
import com.example.model.ArProjection
import com.example.model.ArViewpoint
import com.example.model.ArViewpoints
import org.json.JSONArray
import org.json.JSONObject

object HeritageArScenes {
    private val resources = mapOf(
        "ar_paoay_ground" to R.drawable.ar_paoay_ground,
        "ar_bojeador_ground" to R.drawable.ar_bojeador_ground,
        "ar_bojeador_west_wing" to R.drawable.ar_bojeador_west_wing,
        "ar_bangui_coast" to R.drawable.ar_bangui_coast,
        "ar_paoay_facade" to R.drawable.ar_paoay_facade,
        "ar_paoay_bell_tower" to R.drawable.ar_paoay_bell_tower,
        "ar_paoay_buttress" to R.drawable.ar_paoay_buttress,
        "ar_bojeador_base" to R.drawable.ar_bojeador_base,
        "ar_bojeador_tower" to R.drawable.ar_bojeador_tower,
        "ar_bojeador_lantern" to R.drawable.ar_bojeador_lantern,
        "ar_bangui_tower" to R.drawable.ar_bangui_tower,
        "ar_bangui_hub" to R.drawable.ar_bangui_hub,
        "ar_bangui_blades" to R.drawable.ar_bangui_blades,
        "ar_malacanang_facade" to R.drawable.ar_malacanang_facade,
        "ar_malacanang_roof" to R.drawable.ar_malacanang_roof,
        "ar_malacanang_veranda" to R.drawable.ar_malacanang_veranda,
        "ar_dunes_background" to R.drawable.ar_dunes_background,
        "ar_dunes_middle" to R.drawable.ar_dunes_middle,
        "ar_dunes_foreground" to R.drawable.ar_dunes_foreground,
        "ar_dunes_depth" to R.drawable.ar_dunes_depth
    )
    @Volatile private var cached: Map<String, ArScene>? = null
    @Volatile private var cachedViewpoints: ArViewpoints? = null

    fun load(context: Context): Map<String, ArScene> = cached ?: synchronized(this) {
        cached ?: parse(context.assets.open("ar/scenes.json").bufferedReader().use { it.readText() })
            .also { cached = it }
    }

    fun parse(json: String): Map<String, ArScene> {
        val root = JSONObject(json)
        require(root.getInt("version") == 1) { "Unsupported AR scene version" }
        val scenes = root.getJSONArray("scenes")
        val result = linkedMapOf<String, ArScene>()
        for (index in 0 until scenes.length()) {
            val source = scenes.getJSONObject(index)
            val id = source.getString("landmarkId")
            val landmark = requireNotNull(HeritageCatalog.landmarks.find { it.id == id })
            require(id !in result) { "Duplicate AR scene: $id" }
            val parts = source.getJSONArray("parts")
            val parsed = (0 until parts.length()).map { partIndex ->
                val part = parts.getJSONObject(partIndex)
                val position = pair(part.getJSONArray("position"))
                val dimensions = pair(part.getJSONArray("size"))
                val pivot = pair(part.getJSONArray("pivot"))
                val depth = part.getDouble("depth").toFloat()
                val explode = pair(part.getJSONArray("explodeOffset"))
                val animation = part.getString("animation")
                val highlight = if (part.isNull("highlightIndex")) null else part.getInt("highlightIndex")
                require(position.x in 0f..1f && position.y in 0f..1f)
                require(dimensions.x > 0f && dimensions.y > 0f && dimensions.x <= 2f && dimensions.y <= 2f)
                require(pivot.x in 0f..1f && pivot.y in 0f..1f && depth in 0f..1f)
                require(explode.x in -1f..1f && explode.y in -1f..1f)
                require(animation in setOf("none", "rotate")) { "Unknown component animation" }
                require(highlight == null || highlight in landmark.structuralHighlights.indices)
                ArPart(
                    part.getString("id").also { require(it.isNotBlank()) },
                    part.getString("title").also { require(it.isNotBlank()) }, highlight,
                    requireNotNull(resources[part.getString("asset")]) { "Missing AR drawable" },
                    position, Size(dimensions.x, dimensions.y), pivot, depth, explode, animation,
                    if (part.isNull("depthMap")) null else requireNotNull(resources[part.getString("depthMap")])
                )
            }
            require(parsed.isNotEmpty() && parsed.map { it.id }.distinct().size == parsed.size)
            result[id] = ArScene(id, source.getBoolean("illustrative"), parsed.sortedBy { it.depth })
        }
        require(result.keys == HeritageCatalog.landmarks.map { it.id }.toSet()) { "Incomplete AR manifest" }
        val partIds = result.values.flatMap { it.parts }.map { it.id }
        require(partIds.distinct().size == partIds.size) { "Duplicate AR component" }
        return result
    }

    fun loadViewpoints(context: Context): ArViewpoints = cachedViewpoints ?: synchronized(this) {
        cachedViewpoints ?: parseViewpoints(
            context.assets.open("ar/viewpoints.json").bufferedReader().use { it.readText() },
            load(context).values.flatMap { it.parts }.map { it.id }.toSet()
        ).also { cachedViewpoints = it }
    }

    fun parseViewpoints(json: String, partIds: Set<String>): ArViewpoints {
        val root = JSONObject(json)
        require(root.getInt("version") == 1)
        val source = root.getJSONObject("projection")
        require(source.getString("model") == "reference_compensated_perspective")
        fun number(objectValue: JSONObject, key: String): Float = objectValue.getDouble(key).toFloat().also {
            require(it.isFinite()) { "Invalid AR value: $key" }
        }
        fun range(key: String, minimum: Float, maximum: Float): ClosedFloatingPointRange<Float> {
            val values = pair(source.getJSONArray(key))
            require(values.x >= minimum && values.y <= maximum && values.x < values.y)
            return values.x..values.y
        }
        val projection = ArProjection(
            number(source, "focalLength"), number(source, "depthScale"), pair(source.getJSONArray("center")),
            number(source, "nearDenominator"), range("yawRange", -45f, 45f),
            range("pitchRange", -30f, 30f), range("zoomRange", 0.1f, 3f)
        )
        require(projection.focalLength > 0 && projection.depthScale in 0f..projection.focalLength)
        require(projection.nearDenominator > 0 && projection.nearDenominator <= projection.focalLength)
        require(projection.center.x in 0f..1f && projection.center.y in 0f..1f)
        val overrides = root.getJSONObject("assemblyDepthOverrides")
        val depths = overrides.keys().asSequence().associateWith { id ->
            require(id in partIds) { "Unknown assembly component: $id" }
            number(overrides, id).also { require(it in 0f..1f) }
        }
        val presets = root.getJSONArray("presets")
        val views = (0 until presets.length()).map { index ->
            val value = presets.getJSONObject(index)
            ArViewpoint(value.getString("id"), value.getString("label"), number(value, "yaw"),
                number(value, "pitch"), number(value, "zoom")).also {
                require(it.label.isNotBlank() && it.yaw in projection.yawRange && it.pitch in projection.pitchRange && it.zoom in projection.zoomRange)
            }
        }
        require(views.size == 3 && views.map { it.id }.toSet() == setOf("left", "front", "right"))
        val modeArray = root.getJSONArray("modes")
        val modes = (0 until modeArray.length()).associate { index ->
            val mode = modeArray.getJSONObject(index)
            mode.getString("id") to number(mode, "explodeProgress")
        }
        require(modeArray.length() == 2 && modes == mapOf("assembled" to 0f, "exploded" to 1f))
        val timing = root.getJSONObject("transitionMs")
        fun duration(key: String) = timing.getInt(key).also { require(it in 0..2000) }
        return ArViewpoints(projection, depths, views, modes, duration("view"), duration("explode"), duration("reset"))
    }

    private fun pair(array: JSONArray): Offset {
        require(array.length() == 2)
        val x = array.getDouble(0).toFloat()
        val y = array.getDouble(1).toFloat()
        require(x.isFinite() && y.isFinite())
        return Offset(x, y)
    }
}
