package com.example.motoparktracker

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FrequentSpot(
    val id: Int,
    var name: String,
    var count: Int
)

data class VehicleRecord(
    val id: String,
    var name: String,
    var spotName: String = "尚未記錄",
    var note: String = "",
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var updatedAt: String = "尚未記錄"
)

object StorageManager {
    private const val PREF_NAME = "moto_park_prefs"
    private const val KEY_SPOTS = "frequent_spots_json"
    private const val KEY_VEHICLES = "vehicles_json"
    private const val KEY_SELECTED_VEHICLE_ID = "selected_vehicle_id"
    private const val KEY_THEME_MODE = "theme_mode" // 0: follow system, 1: light, 2: dark

    private val defaultSpotNames = listOf(
        "家門口騎樓",
        "巷口機車停車格",
        "對面超商旁",
        "地下室 B1 機車區",
        "捷運站出口旁",
        "公司樓下停車區",
        "公園旁人行道車格",
        "鄰居騎樓側邊"
    )

    fun getThemeMode(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    }

    fun setThemeMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_THEME_MODE, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun getSpots(context: Context): MutableList<FrequentSpot> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SPOTS, null)
        val list = mutableListOf<FrequentSpot>()
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FrequentSpot(
                        id = obj.getInt("id"),
                        name = obj.getString("name"),
                        count = obj.getInt("count")
                    )
                )
            }
        } else {
            defaultSpotNames.forEachIndexed { index, name ->
                list.add(FrequentSpot(id = index + 1, name = name, count = 0))
            }
            saveSpots(context, list)
        }
        // 愈常選自動排愈上面
        return list.sortedWith(compareByDescending<FrequentSpot> { it.count }.thenBy { it.id }).toMutableList()
    }

    fun saveSpots(context: Context, spots: List<FrequentSpot>) {
        val arr = JSONArray()
        spots.forEach { s ->
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("name", s.name)
            obj.put("count", s.count)
            arr.put(obj)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SPOTS, arr.toString()).apply()
    }

    fun incrementSpotCount(context: Context, spotId: Int) {
        val spots = getSpots(context)
        val target = spots.find { it.id == spotId }
        if (target != null) {
            target.count += 1
            saveSpots(context, spots)
        }
    }

    fun resetSpotCounts(context: Context) {
        val spots = getSpots(context).sortedBy { it.id }
        spots.forEach { it.count = 0 }
        saveSpots(context, spots)
    }

    fun getVehicles(context: Context): MutableList<VehicleRecord> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_VEHICLES, null)
        val list = mutableListOf<VehicleRecord>()
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    VehicleRecord(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        spotName = obj.optString("spotName", "尚未記錄"),
                        note = obj.optString("note", ""),
                        lat = obj.optDouble("lat", 0.0),
                        lng = obj.optDouble("lng", 0.0),
                        updatedAt = obj.optString("updatedAt", "尚未記錄")
                    )
                )
            }
        }
        if (list.isEmpty()) {
            list.add(VehicleRecord(id = "v1", name = "🛵 白牌速克達"))
            list.add(VehicleRecord(id = "v2", name = "🏍️ 假日重機"))
            saveVehicles(context, list)
        }
        return list
    }

    fun saveVehicles(context: Context, vehicles: List<VehicleRecord>) {
        val arr = JSONArray()
        vehicles.forEach { v ->
            val obj = JSONObject()
            obj.put("id", v.id)
            obj.put("name", v.name)
            obj.put("spotName", v.spotName)
            obj.put("note", v.note)
            obj.put("lat", v.lat)
            obj.put("lng", v.lng)
            obj.put("updatedAt", v.updatedAt)
            arr.put(obj)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_VEHICLES, arr.toString()).apply()
    }

    fun getSelectedVehicle(context: Context): VehicleRecord {
        val vehicles = getVehicles(context)
        val selectedId = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED_VEHICLE_ID, vehicles.first().id)
        return vehicles.find { it.id == selectedId } ?: vehicles.first()
    }

    fun setSelectedVehicleId(context: Context, vehicleId: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SELECTED_VEHICLE_ID, vehicleId).apply()
    }

    fun cycleNextVehicle(context: Context): VehicleRecord {
        val vehicles = getVehicles(context)
        val current = getSelectedVehicle(context)
        val idx = vehicles.indexOfFirst { it.id == current.id }
        val next = vehicles[(idx + 1) % vehicles.size]
        setSelectedVehicleId(context, next.id)
        return next
    }

    fun updateVehicleParking(
        context: Context,
        vehicleId: String,
        spotName: String,
        note: String,
        lat: Double,
        lng: Double
    ) {
        val vehicles = getVehicles(context)
        val target = vehicles.find { it.id == vehicleId } ?: return
        val nowStr = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())
        target.spotName = spotName
        target.note = note
        target.lat = lat
        target.lng = lng
        target.updatedAt = nowStr
        saveVehicles(context, vehicles)
    }
}
