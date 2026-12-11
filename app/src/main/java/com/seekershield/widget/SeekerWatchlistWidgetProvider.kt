package com.seekershield.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.seekershield.MainActivity
import com.seekershield.R
import com.seekershield.data.SeekerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SeekerWatchlistWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateAllWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SeekerWatchlistWidgetProvider::class.java))
            updateAllWidgets(context, mgr, ids)
        }
    }

    private fun updateAllWidgets(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = SeekerRepository()
                val (solPrice, solChange) = runCatching { repo.fetchSolPriceUsdAndChange() }
                    .getOrDefault(0.0 to 0.0)
                val prefs = context.getSharedPreferences("seekershield_prefs", Context.MODE_PRIVATE)
                val lastAudited = prefs.getString("last_audited_summary", "Tap to scan any Solana token QR")
                    ?: "Tap to scan any Solana token QR"

                val sign = if (solChange >= 0) "+" else ""
                val priceLine = if (solPrice > 0.0) {
                    "SOL \$${"%.2f".format(solPrice)} ($sign${"%.2f".format(solChange)}%)"
                } else {
                    "SOL: Tap Sync to refresh"
                }

                val openIntent = Intent(context, MainActivity::class.java)
                val openPi = PendingIntent.getActivity(
                    context,
                    0,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val refreshIntent = Intent(context, SeekerWatchlistWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH
                }
                val refreshPi = PendingIntent.getBroadcast(
                    context,
                    1,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_seeker_watchlist).apply {
                        setTextViewText(R.id.widget_sol_price, priceLine)
                        setTextViewText(R.id.widget_secondary, lastAudited)
                        setOnClickPendingIntent(R.id.widget_root, openPi)
                        setOnClickPendingIntent(R.id.widget_refresh, refreshPi)
                    }
                    manager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.seekershield.ACTION_REFRESH_WIDGET"
    }
}
