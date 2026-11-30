package mv.haluvi.queue.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import mv.haluvi.queue.MainActivity
import mv.haluvi.queue.R
import mv.haluvi.queue.data.LiveProviderRepository
import mv.haluvi.queue.data.ProviderAdapterRegistry
import mv.haluvi.queue.data.AaahQueueSnapshot
import mv.haluvi.queue.data.TokenProgressStatus
import java.util.concurrent.TimeUnit

class QueueAlertWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val preferences = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return Result.success()
        val tokens = preferences.getStringSet(KEY_TOKENS, emptySet()).orEmpty().toList()
        if (tokens.isEmpty()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                applicationContext, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return Result.success()

        return try {
            val adapter = ProviderAdapterRegistry(LiveProviderRepository()).get("aaah") ?: return Result.success()
            val snapshot = adapter.fetchQueueSnapshot() as? AaahQueueSnapshot ?: return Result.success()
            if (!snapshot.isLive) return Result.success()
            val editor = preferences.edit()
            val recentlyCheckedInForeground = System.currentTimeMillis() -
                preferences.getLong(KEY_FOREGROUND_CHECK_AT, 0L) < FOREGROUND_DUPLICATE_WINDOW_MS
            for (token in tokens) {
                val progress = adapter.trackExistingToken(snapshot, token) ?: continue
                val key = "$ALERT_LEVEL_PREFIX$token"
                val previousLevel = preferences.getInt(key, 0)
                val level = when (progress.status) {
                    TokenProgressStatus.NEXT -> 1
                    TokenProgressStatus.NOW_SERVING -> 2
                    else -> 0
                }
                if (level > previousLevel && !recentlyCheckedInForeground) {
                    postStatusNotification(token, progress.status)
                }
                if (level > previousLevel) editor.putInt(key, level)
            }
            editor.apply()
            Result.success()
        } catch (_: Exception) {
            // Avoid rapid retries against public provider feeds; the next scheduled cycle will retry.
            Result.success()
        }
    }

    private fun postStatusNotification(token: String, status: TokenProgressStatus) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                applicationContext, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Queue token updates", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val title = when (status) {
            TokenProgressStatus.NOW_SERVING -> "Token $token is being served"
            TokenProgressStatus.NEXT -> "Token $token is next"
            else -> return
        }
        val intent = Intent(applicationContext, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TRACK_TOKEN, token)
        val pending = PendingIntent.getActivity(
            applicationContext, token.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText("Alif Alif Atoll Hospital queue status changed. Open Haluvi Queue for details.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(token.hashCode(), notification)
    }

    companion object {
        private const val PREFS = "haluvi_queue"
        private const val KEY_ENABLED = "background_notifications"
        private const val KEY_TOKENS = "aaah_tokens"
        private const val ALERT_LEVEL_PREFIX = "aaah_alert_level_"
        private const val KEY_FOREGROUND_CHECK_AT = "aaah_foreground_check_at"
        private const val CHANNEL_ID = "queue_token_updates"
        private const val UNIQUE_WORK = "haluvi_queue_aaah_token_updates"
        private const val FOREGROUND_DUPLICATE_WINDOW_MS = 120_000L
        fun updateSchedule(context: Context, enabled: Boolean, tokens: Set<String>) {
            val manager = WorkManager.getInstance(context)
            if (!enabled || tokens.isEmpty()) {
                manager.cancelUniqueWork(UNIQUE_WORK)
                return
            }
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request: PeriodicWorkRequest = PeriodicWorkRequestBuilder<QueueAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            manager.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
