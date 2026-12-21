package com.example.parkingtracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

class ParkingWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION_GPS = "com.example.parkingtracker.ACTION_GPS"
        const val ACTION_NEXT_VEHICLE = "com.example.parkingtracker.ACTION_NEXT_VEHICLE"

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ParkingWidgetProvider::class.java))
            ids.forEach { updateOne(ctx, mgr, it) }
        }

        fun updateOne(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_parking_2col)
            val v = StorageManager.getSelectedVehicle(ctx)
            views.setTextViewText(R.id.tv_widget_vehicle, "${v.name} ⇄")
            views.setTextViewText(R.id.tv_widget_spot, if (v.note.isNotBlank()) "${v.spot}・${v.note}" else v.spot)

            val openApp = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, openApp)

            val nextV = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ParkingWidgetProvider::class.java).setAction(ACTION_NEXT_VEHICLE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.tv_widget_vehicle, nextV)

            val gpsP = PendingIntent.getBroadcast(ctx, 2, Intent(ctx, ParkingWidgetProvider::class.java).setAction(ACTION_GPS), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.btn_widget_gps, gpsP)

            val uri = if (v.lat != 0.0 && v.lng != 0.0) Uri.parse("google.navigation:q=${v.lat},${v.lng}&mode=w") else Uri.parse("geo:0,0?q=${Uri.encode(v.spot)}")
            val navP = PendingIntent.getActivity(ctx, 3, Intent(Intent.ACTION_VIEW, uri), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.btn_widget_nav, navP)

            mgr.updateAppWidget(id, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { updateOne(context, appWidgetManager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_NEXT_VEHICLE -> { StorageManager.cycleVehicle(context); updateAll(context) }
            ACTION_GPS -> { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
