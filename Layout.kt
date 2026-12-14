package com.kiaplay

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un widget en el tablero. Posición y tamaño son fracciones (0..1) de la pantalla,
 *  así el diseño se adapta a cualquier tablet. */
data class WidgetSpec(
    val id: String,
    val type: String,
    var x: Float,
    var y: Float,
    var w: Float,
    var h: Float
)

object LayoutStore {
    private const val PREFS = "kiaplay"
    private const val KEY = "layout"

    fun defaults(): MutableList<WidgetSpec> = mutableListOf(
        WidgetSpec("clock", "clock", 0.02f, 0.04f, 0.30f, 0.36f),
        WidgetSpec("music", "music", 0.34f, 0.04f, 0.64f, 0.52f),
        WidgetSpec("speed", "speed", 0.02f, 0.44f, 0.30f, 0.36f),
        WidgetSpec("apps", "apps", 0.34f, 0.60f, 0.64f, 0.20f)
    )

    fun load(ctx: Context): MutableList<WidgetSpec> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return defaults()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                WidgetSpec(
                    o.getString("id"), o.getString("type"),
                    o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                    o.getDouble("w").toFloat(), o.getDouble("h").toFloat()
                )
            }
        } catch (e: Exception) {
            defaults()
        }
    }

    fun save(ctx: Context, list: List<WidgetSpec>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("type", it.type)
                put("x", it.x.toDouble()); put("y", it.y.toDouble())
                put("w", it.w.toDouble()); put("h", it.h.toDouble())
            })
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
