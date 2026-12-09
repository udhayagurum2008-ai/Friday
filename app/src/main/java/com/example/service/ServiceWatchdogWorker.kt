package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

private const val TAG = "ServiceWatchdogWorker"
private const val UNIQUE_WORK_NAME = "friday_listener_watchdog"

class ServiceWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "Watchdog verifying Friday listener availability")
        // Attempt gentle restart if mic permission is held; safely no-ops if Android background FGS rules restrict it
        FridayListenerService.start(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<ServiceWatchdogWorker>(
                    15,
                    TimeUnit.MINUTES
                ).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
