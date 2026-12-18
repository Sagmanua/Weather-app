package com.example.weather

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.io.IOException
import java.util.concurrent.TimeUnit

class RainWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val repository = WeatherRepository.get(context)
        return try {
            if (!repository.alerts()) return Result.success()
            val place = repository.cached()?.place ?: return Result.success()
            val tomorrow = repository.load(place).days[1]
            val probability = tomorrow.precipitation ?: return Result.success()
            if (probability <= 60 || repository.lastAlert() == tomorrow.date) return Result.success()
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED) return Result.success()
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL, context.getString(R.string.alerts), NotificationManager.IMPORTANCE_DEFAULT
            ))
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return Result.success()
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(1, NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.rain_title))
                .setContentText(context.getString(R.string.rain_body, place.name.ifEmpty { context.getString(R.string.nearby) }, probability))
                .setContentIntent(open).setAutoCancel(true).build())
            repository.recordAlert(tomorrow.date)
            Result.success()
        } catch (failure: WeatherFailure) {
            if (failure.reason == Failure.INVALID) Result.failure() else Result.retry()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: SQLiteException) {
            Result.retry()
        }
    }

    companion object {
        private const val CHANNEL = "rain_forecast"
        fun schedule(context: Context, enabled: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<RainWorker>(3, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                manager.enqueueUniquePeriodicWork(CHANNEL, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                manager.cancelUniqueWork(CHANNEL)
            }
        }
    }
}
