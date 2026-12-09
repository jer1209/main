package com.example.motoparktracker

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class ParkingWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_UPDATE_GPS = "com.example.motoparktracker.ACTION_WIDGET_UPDATE_GPS"
        const val ACTION_WIDGET_NEXT_VEHICLE = "com.example.motoparktracker.ACTION_WIDGET_NEXT_VEHICLE"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ParkingWidgetProvider::class.java))
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                updateSingleWidget(context, manager, id, options)
            }
        }

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            newOptions: Bundle? = null
        ) {
            val options = newOptions ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
            // 高度小於 95dp 視為 4x1 精簡版，否則為 4x2 標準版
            val isCompact4x1 = minHeight < 95

            val layoutId = if (isCompact4x1) R.layout.widget_parking_4x1 else R.layout.widget_parking_4x2
            val views = RemoteViews(context.packageName, layoutId)

            val vehicle = StorageManager.getSelectedVehicle(context)
            val noteDisplay = if (vehicle.note.isNotBlank()) vehicle.note else "無詳細註記・點擊可編輯"

            if (isCompact4x1) {
                views.setTextViewText(R.id.tv_widget_vehicle, "${vehicle.name} ⇄")
                views.setTextViewText(R.id.tv_widget_spot, vehicle.spotName)
                views.setTextViewText(R.id.tv_widget_note, "${vehicle.updatedAt} · $noteDisplay")
            } else {
                views.setTextViewText(R.id.tv_widget_vehicle, "${vehicle.name} ⇄")
                views.setTextViewText(R.id.tv_widget_time, "更新：${vehicle.updatedAt}")
                views.setTextViewText(R.id.tv_widget_spot, vehicle.spotName)
                views.setTextViewText(R.id.tv_widget_note, noteDisplay)
            }

            // 1. 點擊小工具空白區 -> 開啟主 App
            val openAppIntent = Intent(context, MainActivity::class.java)
            val openAppPending = PendingIntent.getActivity(
                context, 0, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPending)

            // 2. 點擊車輛膠囊 -> 切換下一台車
            val nextVehicleIntent = Intent(context, ParkingWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_NEXT_VEHICLE
            }
            val nextVehiclePending = PendingIntent.getBroadcast(
                context, 1, nextVehicleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.tv_widget_vehicle, nextVehiclePending)

            // 3. 點擊更新定位按鈕 -> 背景抓取 GPS 並更新時間與座標
            val gpsIntent = Intent(context, ParkingWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_UPDATE_GPS
            }
            val gpsPending = PendingIntent.getBroadcast(
                context, 2, gpsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_widget_gps, gpsPending)

            // 4. 點擊導航按鈕 -> 直接喚醒 Google Maps 導航到座標或地點名稱
            val mapUri = if (vehicle.lat != 0.0 && vehicle.lng != 0.0) {
                Uri.parse("google.navigation:q=${vehicle.lat},${vehicle.lng}&mode=w")
            } else {
                Uri.parse("geo:0,0?q=${Uri.encode(vehicle.spotName)}")
            }
            val navIntent = Intent(Intent.ACTION_VIEW, mapUri).apply {
                setPackage("com.google.android.apps.maps")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val navPending = PendingIntent.getActivity(
                context, 3, navIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_widget_nav, navPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_NEXT_VEHICLE -> {
                val next = StorageManager.cycleNextVehicle(context)
                updateAllWidgets(context)
                Toast.makeText(context, "已切換至：${next.name}", Toast.LENGTH_SHORT).show()
            }
            ACTION_WIDGET_UPDATE_GPS -> {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (!hasPermission) {
                    Toast.makeText(context, "請先開啟 App 允許定位權限", Toast.LENGTH_SHORT).show()
                    return
                }

                Toast.makeText(context, "正在抓取目前 GPS 定位...", Toast.LENGTH_SHORT).show()
                val fusedClient = LocationServices.getFusedLocationProviderClient(context)
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { location ->
                        val vehicle = StorageManager.getSelectedVehicle(context)
                        val lat = location?.latitude ?: vehicle.lat
                        val lng = location?.longitude ?: vehicle.lng
                        val spot = if (vehicle.spotName == "尚未記錄") "小工具快速定位點" else vehicle.spotName
                        StorageManager.updateVehicleParking(
                            context = context,
                            vehicleId = vehicle.id,
                            spotName = spot,
                            note = vehicle.note,
                            lat = lat,
                            lng = lng
                        )
                        updateAllWidgets(context)
                        Toast.makeText(context, "✅ ${vehicle.name} 定位已更新！", Toast.LENGTH_SHORT).show()
                    }
            }
        }
    }
}
