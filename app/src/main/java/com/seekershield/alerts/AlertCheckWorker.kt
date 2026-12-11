package com.seekershield.alerts

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seekershield.data.SeekerRepository
import org.json.JSONArray
import java.util.concurrent.TimeUnit

class AlertCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ALERTS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        if (arr.length() == 0) return Result.success()

        val repo = SeekerRepository()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val mint = item.optString("mint")
            val symbol = item.optString("symbol", "TOKEN")
            val direction = item.optString("direction", "BELOW")
            val target = item.optDouble("targetUsd", 0.0)
            if (mint.isBlank() || target <= 0.0) continue

            val live = runCatching { repo.fetchTokenPriceUsd(mint) }.getOrNull() ?: continue
            if (live <= 0.0) continue

            val hit = (direction == "ABOVE" && live >= target) || (direction == "BELOW" && live <= target)
            if (hit) {
                AlertNotificationHelper.showPriceAlert(
                    context = applicationContext,
                    notificationId = mint.hashCode(),
                    title = "SeekerShield Alert: $symbol hit \$${"%.6f".format(live)}",
                    body = "$symbol crossed your $direction \$${"%.6f".format(target)} trigger. Tap to audit liquidity & swap safely. (CoinGecko API)",
                    mint = mint,
                )
            }
        }
        return Result.success()
    }

    companion object {
        const val PREFS_NAME = "seekershield_prefs"
        const val KEY_ALERTS = "alerts_json"
        private const val WORK_NAME = "seekershield_periodic_alerts"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<AlertCheckWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
