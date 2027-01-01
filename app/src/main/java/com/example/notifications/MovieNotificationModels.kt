package com.example.notifications

import android.content.Context
import org.json.JSONObject

/** Lightweight representation of a movie/series entry fetched from Firebase RTDB. */
data class MovieNotificationItem(
  val id: String,
  val title: String,
  val description: String,
  val posterUrl: String,
  val bannerUrl: String,
  val category: String,
  val year: String,
  val duration: String,
  val createdAt: Long,
) {
  val isSeries: Boolean
    get() = category.equals("Series", ignoreCase = true)

  val preferredBannerImageUrl: String
    get() = bannerUrl.ifBlank { posterUrl }

  val preferredThumbnailUrl: String
    get() = posterUrl.ifBlank { bannerUrl }

  fun buildSubtitle(): String {
    val parts = listOf(year, duration, category).filter { it.isNotBlank() }
    return if (parts.isNotEmpty()) parts.joinToString(" • ") else description.take(120)
  }
}

/**
 * Pure parser and diff helper for Firebase Realtime Database `/movies.json` snapshots.
 * Tracks seen movie IDs in SharedPreferences so existing titles never spam the user on first launch.
 */
object MovieCatalogNotifier {

  const val FIREBASE_MOVIES_URL = "https://movie-11040-default-rtdb.firebaseio.com/movies.json"
  private const val PREFS_NAME = "sf_notifications"
  private const val KEY_INITIALIZED = "seen_initialized"
  private const val KEY_SEEN_IDS = "seen_movie_ids"
  private const val MAX_NOTIFICATIONS_PER_BATCH = 3
  private const val MAX_SEEN_IDS = 1500

  fun parseMoviesJson(rawJson: String): List<MovieNotificationItem> {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty() || trimmed == "null") return emptyList()

    val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
    val result = mutableListOf<MovieNotificationItem>()
    val keys = root.keys()
    while (keys.hasNext()) {
      val id = keys.next()
      val obj = root.optJSONObject(id) ?: continue
      parseMovieObject(id, obj)?.let(result::add)
    }

    result.sortByDescending { it.createdAt }
    return result
  }

  /** Parses a single movie object returned by a Firebase RTDB SSE `put` event at `/<movieId>`. */
  fun parseSingleMovieJson(id: String, rawJson: String): MovieNotificationItem? {
    val trimmed = rawJson.trim()
    if (id.isBlank() || trimmed.isEmpty() || trimmed == "null") return null
    val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
    return parseMovieObject(id, obj)
  }

  private fun parseMovieObject(id: String, obj: JSONObject): MovieNotificationItem? {
    val cleanId = id.trim()
    val title = obj.optNonNullString("title")
    if (cleanId.isBlank() || title.isBlank()) return null

    return MovieNotificationItem(
      id = cleanId,
      title = title,
      description = obj.optNonNullString("description"),
      posterUrl = obj.optNonNullString("posterUrl"),
      bannerUrl = obj.optNonNullString("bannerUrl"),
      category = obj.optNonNullString("category").ifBlank { "Movie" },
      year = obj.optNonNullString("year"),
      duration = obj.optNonNullString("duration"),
      createdAt = obj.optLong("createdAt", 0L),
    )
  }

  private fun JSONObject.optNonNullString(key: String): String {
    if (!has(key) || isNull(key)) return ""
    val value = optString(key, "").trim()
    return if (value.equals("null", ignoreCase = true)) "" else value
  }

  /**
   * Computes newly uploaded movies compared to [previouslySeenIds].
   * On first run ([isInitialized] == false), returns an empty list so old titles do not trigger a
   * notification burst.
   */
  fun findNewMoviesToNotify(
    movies: List<MovieNotificationItem>,
    previouslySeenIds: Set<String>,
    isInitialized: Boolean,
    maxPerBatch: Int = MAX_NOTIFICATIONS_PER_BATCH,
  ): List<MovieNotificationItem> {
    if (!isInitialized) return emptyList()
    return movies
      .filter { it.id !in previouslySeenIds }
      .sortedByDescending { it.createdAt }
      .take(maxPerBatch)
  }

  /** Updates persisted seen movie IDs and returns only newly uploaded titles to notify. */
  @Synchronized
  fun diffAndPersist(
    context: Context,
    movies: List<MovieNotificationItem>,
  ): List<MovieNotificationItem> {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val isInitialized = prefs.getBoolean(KEY_INITIALIZED, false)
    val seenIds = HashSet(prefs.getStringSet(KEY_SEEN_IDS, emptySet()).orEmpty())

    val newMovies = findNewMoviesToNotify(movies, seenIds, isInitialized)

    val updatedIds = HashSet<String>(seenIds)
    movies.forEach { updatedIds.add(it.id) }
    val bounded =
      if (updatedIds.size > MAX_SEEN_IDS) {
        HashSet(updatedIds.toList().takeLast(MAX_SEEN_IDS))
      } else {
        updatedIds
      }

    prefs
      .edit()
      .putBoolean(KEY_INITIALIZED, true)
      .putStringSet(KEY_SEEN_IDS, bounded)
      .apply()

    return newMovies
  }

  /**
   * Handles a single real-time movie arrival from SSE. Returns `true` if this movie is brand new
   * and should trigger an instant notification right away.
   */
  @Synchronized
  fun diffAndPersistSingle(
    context: Context,
    movie: MovieNotificationItem,
  ): Boolean {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val isInitialized = prefs.getBoolean(KEY_INITIALIZED, false)
    val seenIds = HashSet(prefs.getStringSet(KEY_SEEN_IDS, emptySet()).orEmpty())

    if (movie.id in seenIds) return false

    seenIds.add(movie.id)
    val bounded =
      if (seenIds.size > MAX_SEEN_IDS) {
        HashSet(seenIds.toList().takeLast(MAX_SEEN_IDS))
      } else {
        seenIds
      }

    prefs
      .edit()
      .putBoolean(KEY_INITIALIZED, true)
      .putStringSet(KEY_SEEN_IDS, bounded)
      .apply()

    return isInitialized
  }
}
