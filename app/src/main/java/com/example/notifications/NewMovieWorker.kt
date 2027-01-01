package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Reliable background sync worker that backs up the real-time SSE listener: checks Firebase RTDB
 * for newly uploaded movies, updates the offline catalog cache, and posts rich poster alerts.
 */
class NewMovieWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    return try {
      val json = fetchMoviesJson() ?: return Result.retry()
      MovieCatalogCache.write(applicationContext, json)
      val movies = MovieCatalogNotifier.parseMoviesJson(json)
      val newMovies = MovieCatalogNotifier.diffAndPersist(applicationContext, movies)
      newMovies.forEach { movie ->
        MovieNotificationHelper.showNewMovieNotification(applicationContext, movie)
      }
      Result.success()
    } catch (t: Throwable) {
      Log.w(TAG, "New movie check failed: ${t.message}")
      Result.retry()
    }
  }

  private fun fetchMoviesJson(): String? {
    var conn: HttpURLConnection? = null
    return try {
      conn =
        (URL(MovieCatalogNotifier.FIREBASE_MOVIES_URL).openConnection() as? HttpURLConnection)
          ?: return null
      conn.connectTimeout = 10_000
      conn.readTimeout = 12_000
      conn.requestMethod = "GET"
      conn.setRequestProperty("Accept", "application/json")
      conn.setRequestProperty("Cache-Control", "no-cache")
      if (conn.responseCode !in 200..299) return null
      conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
      runCatching { conn?.disconnect() }
    }
  }

  companion object {
    private const val TAG = "NewMovieWorker"
  }
}

/** Schedules periodic background checks (every 15 min) and expedited immediate syncs. */
object MovieNotificationScheduler {

  private const val PERIODIC_WORK_NAME = "streamflix_new_movie_periodic"
  private const val IMMEDIATE_WORK_NAME = "streamflix_new_movie_immediate"

  private val connectedConstraints: Constraints =
    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  fun schedulePeriodicCheck(context: Context) {
    val periodicRequest =
      PeriodicWorkRequestBuilder<NewMovieWorker>(15, TimeUnit.MINUTES)
        .setConstraints(connectedConstraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniquePeriodicWork(
        PERIODIC_WORK_NAME,
        ExistingPeriodicWorkPolicy.UPDATE,
        periodicRequest,
      )
  }

  fun checkNow(context: Context) {
    val immediateRequest =
      OneTimeWorkRequestBuilder<NewMovieWorker>()
        .setConstraints(connectedConstraints)
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniqueWork(
        IMMEDIATE_WORK_NAME,
        ExistingWorkPolicy.REPLACE,
        immediateRequest,
      )
  }
}
