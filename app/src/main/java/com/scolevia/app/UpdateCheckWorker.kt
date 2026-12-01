package com.scolevia.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

internal const val OpenUpdatesAction = "com.scolevia.app.OPEN_UPDATES"

class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return Result.success()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val check = AppUpdates(context).check() ?: return Result.retry()
        val update = check.available ?: return Result.success()
        val preferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        if (update.versionCode <= preferences.getLong("notifiedVersion", 0L)) return Result.success()

        val channel = "app-updates"
        manager.createNotificationChannel(NotificationChannel(channel, "Mises à jour", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(channel).importance == NotificationManager.IMPORTANCE_NONE) {
            return Result.success()
        }
        val intent = Intent(context, MainActivity::class.java).setAction(OpenUpdatesAction)
        val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_update_notification)
            .setContentTitle("Scolévia ${update.versionName} est disponible")
            .setContentText("Ouvre Scolévia pour télécharger la mise à jour.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(1, notification)
        preferences.edit().putLong("notifiedVersion", update.versionCode).apply()
        return Result.success()
    }

    companion object {
        internal fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(4, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("scolevia-update-check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
