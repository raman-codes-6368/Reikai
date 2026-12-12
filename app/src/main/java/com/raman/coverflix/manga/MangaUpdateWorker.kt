package com.raman.coverflix.manga

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.raman.coverflix.R
import com.raman.coverflix.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Scheduled library update with a "new chapters" notification. */
class MangaUpdateWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val c = applicationContext
        MangaPrefs.init(c)
        MangaStore.load(c, Prefs(c).activeProfile)
        MangaDownloads.load(c)
        val found = MangaStore.updateLibrary(c)
        if (found.isNotEmpty() && MangaPrefs.updateNotify) notify(c, found)
        Result.success()
    }

    private fun notify(c: Context, found: Map<String, List<MChapter>>) {
        val nm = NotificationManagerCompat.from(c)
        if (!nm.areNotificationsEnabled()) return
        c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "New manga chapters", NotificationManager.IMPORTANCE_DEFAULT))
        val lines = found.entries.joinToString("\n") { (k, v) -> "${MangaStore.manga[k]?.title}: ${v.size} new" }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            PendingIntent.getActivity(c, 71, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val note = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_reikai)
            .setContentTitle("New chapters")
            .setContentText("${found.values.sumOf { it.size }} new chapters in ${found.size} titles")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setContentIntent(open).setAutoCancel(true).build()
        try { nm.notify(7100, note) } catch (_: SecurityException) { }
    }

    companion object {
        private const val CHANNEL = "manga_updates"
        private const val WORK = "reikai_manga_updates"

        fun schedule(c: Context) {
            MangaPrefs.init(c)
            val wm = WorkManager.getInstance(c.applicationContext)
            val hours = MangaPrefs.updateHours
            if (hours <= 0) { wm.cancelUniqueWork(WORK); return }
            val req = PeriodicWorkRequestBuilder<MangaUpdateWorker>(hours.toLong(), TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (MangaPrefs.updateWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .build()
                ).build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
