package com.example.notifications

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/**
 * Maintains a lightweight Server-Sent Events (SSE) stream against Firebase Realtime Database so
 * newly uploaded movies trigger rich poster notifications in real time (~1s latency) while also
 * keeping an offline catalog cache up to date for instant startup on slow networks.
 */
class FirebaseRealtimeMovieWatcher(
  context: Context,
  private val onCatalogUpdated: ((String) -> Unit)? = null,
) {

  private val appContext = context.applicationContext
  private val running = AtomicBoolean(false)
  private val reconnectRequested = AtomicBoolean(false)
  @Volatile private var activeConnection: HttpURLConnection? = null
  private var executor: ExecutorService? = null

  fun start() {
    if (!running.compareAndSet(false, true)) return
    val pool = Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "sf-rtdb-sse").apply { isDaemon = true }
    }
    executor = pool
    pool.execute { runLoop() }
  }

  fun reconnectNow() {
    if (!running.get()) return
    reconnectRequested.set(true)
    runCatching { activeConnection?.disconnect() }
  }

  fun stop() {
    if (!running.compareAndSet(true, false)) return
    runCatching { activeConnection?.disconnect() }
    activeConnection = null
    runCatching { executor?.shutdownNow() }
    executor = null
  }

  private fun runLoop() {
    var backoffMs = INITIAL_BACKOFF_MS
    while (running.get() && !Thread.currentThread().isInterrupted) {
      reconnectRequested.set(false)
      val connectedOk = streamOnce()
      if (!running.get()) break

      if (reconnectRequested.getAndSet(false)) {
        backoffMs = INITIAL_BACKOFF_MS
        continue
      }

      if (connectedOk) {
        backoffMs = INITIAL_BACKOFF_MS
      }
      try {
        Thread.sleep(backoffMs)
      } catch (_: InterruptedException) {
        break
      }
      backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
    }
  }

  private fun streamOnce(): Boolean {
    var conn: HttpURLConnection? = null
    var receivedEvent = false
    return try {
      val url = URL(MovieCatalogNotifier.FIREBASE_MOVIES_URL)
      conn = (url.openConnection() as? HttpURLConnection) ?: return false
      activeConnection = conn
      conn.requestMethod = "GET"
      conn.instanceFollowRedirects = true
      conn.connectTimeout = 12_000
      // Firebase RTDB sends keep-alive events every ~30s
      conn.readTimeout = 65_000
      conn.setRequestProperty("Accept", "text/event-stream")
      conn.setRequestProperty("Cache-Control", "no-cache")

      val code = conn.responseCode
      if (code !in 200..299) {
        Log.w(TAG, "RTDB SSE returned HTTP $code")
        return false
      }

      val reader = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8))
      var currentEvent = ""
      val dataBuilder = StringBuilder()

      while (running.get() && !Thread.currentThread().isInterrupted) {
        val line = reader.readLine() ?: break
        when {
          line.startsWith("event:") -> {
            currentEvent = line.removePrefix("event:").trim()
          }
          line.startsWith("data:") -> {
            if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
            dataBuilder.append(line.removePrefix("data:").trim())
          }
          line.isEmpty() -> {
            if (currentEvent.isNotEmpty()) {
              receivedEvent = true
              handleSseEvent(currentEvent, dataBuilder.toString())
            }
            currentEvent = ""
            dataBuilder.setLength(0)
          }
        }
      }
      receivedEvent
    } catch (t: Throwable) {
      if (running.get() && !reconnectRequested.get()) {
        Log.d(TAG, "RTDB SSE disconnected: ${t.message}")
      }
      receivedEvent
    } finally {
      activeConnection = null
      runCatching { conn?.disconnect() }
    }
  }

  private fun handleSseEvent(event: String, rawData: String) {
    when (event) {
      "put",
      "patch" -> {
        val payload = runCatching { JSONObject(rawData) }.getOrNull() ?: return
        val path = payload.optString("path", "/")
        val dataObj = payload.opt("data")
        if (dataObj == null || dataObj === JSONObject.NULL) return

        val dataJson = dataObj.toString()
        val cleanPath = path.trim('/')
        if (cleanPath.isEmpty()) {
          // Full catalog snapshot (or root patch with multiple movie keys)
          if (event == "put") {
            MovieCatalogCache.write(appContext, dataJson)
            onCatalogUpdated?.invoke(dataJson)
          }
          val movies = MovieCatalogNotifier.parseMoviesJson(dataJson)
          val newMovies = MovieCatalogNotifier.diffAndPersist(appContext, movies)
          newMovies.forEach { movie ->
            MovieNotificationHelper.showNewMovieNotification(appContext, movie)
          }
        } else if (!cleanPath.contains('/')) {
          // Single movie inserted/updated at `/<movieId>` — instant real-time notification!
          val movie = MovieCatalogNotifier.parseSingleMovieJson(cleanPath, dataJson) ?: return
          if (MovieCatalogNotifier.diffAndPersistSingle(appContext, movie)) {
            Log.d(TAG, "Real-time new movie detected: ${movie.title} (${movie.id})")
            MovieNotificationHelper.showNewMovieNotification(appContext, movie)
          }
        }
      }
      "cancel",
      "auth_revoked" -> {
        Log.w(TAG, "RTDB SSE stream signaled: $event")
        reconnectNow()
      }
      // "keep-alive" is a normal heartbeat
    }
  }

  companion object {
    private const val TAG = "MovieRealtimeSSE"
    private const val INITIAL_BACKOFF_MS = 2_000L
    private const val MAX_BACKOFF_MS = 30_000L
  }
}

/** Lightweight internal-storage cache for Firebase `/movies.json` so slow startups load instantly. */
object MovieCatalogCache {
  private const val CACHE_FILE_NAME = "movies_cache.json"

  @Synchronized
  fun write(context: Context, rawJson: String) {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty() || trimmed == "null") return
    runCatching {
      val file = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
      file.writeText(trimmed, Charsets.UTF_8)
    }
  }

  @Synchronized
  fun read(context: Context): String? {
    return runCatching {
      val file = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
      if (!file.exists()) return null
      file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() && it != "null" }
    }.getOrNull()
  }
}
