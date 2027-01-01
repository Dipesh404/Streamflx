package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Battery-safe background worker that checks Firebase Realtime Database for newly uploaded movies
 * and displays rich poster notifications without requiring a backend server.
 */
class NewMovieWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    return try {
      val json = fetchMoviesJson() ?: return Result.retry()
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
      conn = (URL(MovieCatalogNotifier.FIREBASE_MOVIES_URL).openConnection() as? HttpURLConnection)
        ?: return null
      conn.connectTimeout = 10_000
      conn.readTimeout = 10_000
      conn.requestMethod = "GET"
      conn.setRequestProperty("Accept", "application/json")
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

/** Schedules periodic background checks (every 15 min) and immediate foreground syncs. */
object MovieNotificationScheduler {

  private const val PERIODIC_WORK_NAME = "streamflix_new_movie_periodic"
  private const val IMMEDIATE_WORK_NAME = "streamflix_new_movie_immediate"

  private val connectedConstraints: Constraints =
    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  fun schedulePeriodicCheck(context: Context) {
    val periodicRequest =
      PeriodicWorkRequestBuilder<NewMovieWorker>(15, TimeUnit.MINUTES)
        .setConstraints(connectedConstraints)
        .build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniquePeriodicWork(
        PERIODIC_WORK_NAME,
        ExistingPeriodicWorkPolicy.KEEP,
        periodicRequest,
      )
  }

  fun checkNow(context: Context) {
    val immediateRequest =
      OneTimeWorkRequestBuilder<NewMovieWorker>()
        .setConstraints(connectedConstraints)
        .build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniqueWork(
        IMMEDIATE_WORK_NAME,
        ExistingWorkPolicy.KEEP,
        immediateRequest,
      )
  }
}
