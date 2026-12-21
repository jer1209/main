package com.example.parkingtracker

import android.content.Context
import android.graphics.Color
import androidx.appcompat.app.AppCompatDelegate
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SpotItem(val id: Int, var name: String, var count: Int)
data class VehicleItem(
    val id: String,
    var name: String,
    var kind: String = "moto",
    var colorHex: String = "#1076D1",
    var spot: String = "尚未記錄",
    var note: String = "",
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var updatedAt: String = "尚未記錄"
)

object StorageManager {
    private const val PREFS = "parking_tracker_prefs"
    private val defaultSpots = listOf(
        "家門口騎樓", "巷口停車格", "對面超商旁", "地下室 B1",
        "捷運站出口旁", "公司樓下", "公園旁車格", "鄰居騎樓側"
    )

    fun contrastTextColor(hex: String): Int {
        return try {
            val c = Color.parseColor(hex)
            val lum = 0.2126 * (Color.red(c) / 255.0) + 0.7152 * (Color.green(c) / 255.0) + 0.0722 * (Color.blue(c) / 255.0)
            if (lum > 0.45) Color.parseColor("#0F172A") else Color.WHITE
        } catch (_: Exception) { Color.WHITE }
    }

    fun getTheme(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun setTheme(ctx: Context, mode: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("theme", mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun getSpots(ctx: Context): MutableList<SpotItem> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("spots", null)
        val out = mutableListOf<SpotItem>()
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(SpotItem(o.getInt("id"), o.getString("name"), o.getInt("count")))
            }
        } else {
            defaultSpots.forEachIndexed { idx, name -> out.add(SpotItem(idx + 1, name, 0)) }
            saveSpots(ctx, out)
        }
        return out.sortedWith(compareByDescending<SpotItem> { it.count }.thenBy { it.id }).toMutableList()
    }

    fun saveSpots(ctx: Context, list: List<SpotItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("count", it.count)) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("spots", arr.toString()).apply()
    }

    fun incrementSpot(ctx: Context, id: Int) {
        val list = getSpots(ctx)
        list.find { it.id == id }?.let { it.count += 1 }
        saveSpots(ctx, list)
    }

    fun resetSpots(ctx: Context) {
        val list = getSpots(ctx).sortedBy { it.id }
        list.forEach { it.count = 0 }
        saveSpots(ctx, list)
    }

    fun getVehicles(ctx: Context): MutableList<VehicleItem> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("vehicles", null)
        val out = mutableListOf<VehicleItem>()
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(VehicleItem(
                    o.getString("id"), o.getString("name"), o.optString("kind", "moto"),
                    o.optString("colorHex", "#1076D1"), o.optString("spot", "尚未記錄"),
                    o.optString("note", ""), o.optDouble("lat", 0.0), o.optDouble("lng", 0.0),
                    o.optString("updatedAt", "尚未記錄")
                ))
            }
        }
        if (out.isEmpty()) {
            out.add(VehicleItem("v1", "白牌速克達", "moto", "#1076D1"))
            out.add(VehicleItem("v2", "假日重機", "moto", "#DC2626"))
            saveVehicles(ctx, out)
        }
        return out
    }

    fun saveVehicles(ctx: Context, list: List<VehicleItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject()
                .put("id", it.id).put("name", it.name).put("kind", it.kind)
                .put("colorHex", it.colorHex).put("spot", it.spot).put("note", it.note)
                .put("lat", it.lat).put("lng", it.lng).put("updatedAt", it.updatedAt))
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("vehicles", arr.toString()).apply()
    }

    fun getSelectedVehicle(ctx: Context): VehicleItem {
        val list = getVehicles(ctx)
        val id = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("selected_id", list.first().id)
        return list.find { it.id == id } ?: list.first()
    }

    fun setSelectedVehicle(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("selected_id", id).apply()
    }

    fun cycleVehicle(ctx: Context): VehicleItem {
        val list = getVehicles(ctx)
        val cur = getSelectedVehicle(ctx)
        val idx = list.indexOfFirst { it.id == cur.id }
        val next = list[(idx + 1) % list.size]
        setSelectedVehicle(ctx, next.id)
        return next
    }

    fun updateParking(ctx: Context, id: String, spot: String, note: String, lat: Double, lng: Double) {
        val list = getVehicles(ctx)
        val v = list.find { it.id == id } ?: return
        v.spot = spot
        v.note = note
        if (lat != 0.0 && lng != 0.0) { v.lat = lat; v.lng = lng }
        v.updatedAt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())
        saveVehicles(ctx, list)
    }
}
