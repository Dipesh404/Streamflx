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

  fun parseMoviesJson(rawJson: String): List<MovieNotificationItem> {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty() || trimmed == "null") return emptyList()

    val root = JSONObject(trimmed)
    val result = mutableListOf<MovieNotificationItem>()
    val keys = root.keys()
    while (keys.hasNext()) {
      val id = keys.next()
      val obj = root.optJSONObject(id) ?: continue
      val title = obj.optString("title").trim()
      if (id.isBlank() || title.isBlank()) continue

      result.add(
        MovieNotificationItem(
          id = id,
          title = title,
          description = obj.optString("description").trim(),
          posterUrl = obj.optString("posterUrl").trim(),
          bannerUrl = obj.optString("bannerUrl").trim(),
          category = obj.optString("category").trim().ifBlank { "Movie" },
          year = obj.optString("year").trim(),
          duration = obj.optString("duration").trim(),
          createdAt = obj.optLong("createdAt", 0L),
        )
      )
    }

    result.sortByDescending { it.createdAt }
    return result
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
  fun diffAndPersist(
    context: Context,
    movies: List<MovieNotificationItem>,
  ): List<MovieNotificationItem> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val isInitialized = prefs.getBoolean(KEY_INITIALIZED, false)
    val seenIds = prefs.getStringSet(KEY_SEEN_IDS, emptySet())?.toSet().orEmpty()

    val newMovies = findNewMoviesToNotify(movies, seenIds, isInitialized)

    val updatedIds = seenIds.toMutableSet().apply { addAll(movies.map { it.id }) }
    prefs
      .edit()
      .putBoolean(KEY_INITIALIZED, true)
      .putStringSet(KEY_SEEN_IDS, updatedIds)
      .apply()

    return newMovies
  }
}
