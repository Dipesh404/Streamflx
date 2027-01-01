package com.example.playback

import android.content.Context
import java.util.Locale
import org.json.JSONObject

/** Saved playback position for a single Streamtape video/episode. */
data class SavedPlaybackPosition(
  val videoId: String,
  val positionSec: Double,
  val durationSec: Double,
  val updatedAt: Long,
) {
  val progressFraction: Float
    get() =
      if (durationSec > 0.0) {
        (positionSec / durationSec).toFloat().coerceIn(0f, 1f)
      } else {
        0f
      }
}

/**
 * Persists per-video resume timestamps in SharedPreferences so movies and episodes restart right
 * where the viewer left off. Filters out tiny seeks and short pre-roll/bumper clips.
 */
class PlaybackProgressStore(context: Context) {

  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  @Synchronized
  fun savePosition(
    rawVideoId: String,
    positionSec: Double,
    durationSec: Double,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    val videoId = sanitizeVideoId(rawVideoId) ?: return false
    if (!positionSec.isFinite() || positionSec < 0.0 || positionSec > MAX_DURATION_SEC) {
      return false
    }
    val safeDuration =
      if (durationSec.isFinite() && durationSec > 0.0 && durationSec <= MAX_DURATION_SEC) {
        durationSec
      } else {
        0.0
      }

    // Ignore very short clips (ads/bumpers) so we never corrupt the movie's real resume point
    if (safeDuration in 0.01..MIN_REAL_VIDEO_DURATION_SEC) return false

    // If user finished the video (within last 15s or >= 97%), clear resume marker so next play starts fresh
    if (safeDuration > 0.0 && (positionSec >= safeDuration - COMPLETE_TAIL_SEC || positionSec / safeDuration >= COMPLETE_RATIO)) {
      removePosition(videoId)
      return false
    }

    // Ignore accidental opening seconds (< 5s)
    if (positionSec < MIN_RESUME_POSITION_SEC) {
      return false
    }

    val obj =
      JSONObject()
        .put("pos", positionSec)
        .put("dur", safeDuration)
        .put("updatedAt", nowMs)

    prefs.edit().putString(KEY_PREFIX + videoId, obj.toString()).apply()
    return true
  }

  @Synchronized
  fun getPosition(rawVideoId: String): SavedPlaybackPosition? {
    val videoId = sanitizeVideoId(rawVideoId) ?: return null
    val raw = prefs.getString(KEY_PREFIX + videoId, null) ?: return null
    return runCatching {
      val obj = JSONObject(raw)
      val pos = obj.optDouble("pos", 0.0)
      val dur = obj.optDouble("dur", 0.0)
      val updatedAt = obj.optLong("updatedAt", 0L)
      if (!pos.isFinite() || pos < MIN_RESUME_POSITION_SEC) return null
      SavedPlaybackPosition(videoId, pos, if (dur.isFinite() && dur > 0.0) dur else 0.0, updatedAt)
    }.getOrNull()
  }

  @Synchronized
  fun removePosition(rawVideoId: String) {
    val videoId = sanitizeVideoId(rawVideoId) ?: return
    prefs.edit().remove(KEY_PREFIX + videoId).apply()
  }

  @Synchronized
  fun clearAll() {
    val editor = prefs.edit()
    prefs.all.keys.filter { it.startsWith(KEY_PREFIX) }.forEach { editor.remove(it) }
    editor.apply()
  }

  /** Serializes all saved resume entries as a JSON object keyed by Streamtape video ID. */
  @Synchronized
  fun exportAllAsJson(): String {
    val root = JSONObject()
    prefs.all.forEach { (key, value) ->
      if (!key.startsWith(KEY_PREFIX)) return@forEach
      val raw = value as? String ?: return@forEach
      val videoId = key.removePrefix(KEY_PREFIX)
      runCatching {
        root.put(videoId, JSONObject(raw))
      }
    }
    return root.toString()
  }

  companion object {
    private const val PREFS_NAME = "sf_playback_resume"
    private const val KEY_PREFIX = "pos_"
    private const val MIN_RESUME_POSITION_SEC = 5.0
    private const val MIN_REAL_VIDEO_DURATION_SEC = 30.0
    private const val COMPLETE_TAIL_SEC = 15.0
    private const val COMPLETE_RATIO = 0.97
    private const val MAX_DURATION_SEC = 86_400.0

    private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{4,64}$")
    private val EMBED_PATH_REGEX = Regex("/[ev]/([A-Za-z0-9_-]{4,64})(?:/|$|\\?)")

    fun sanitizeVideoId(raw: String?): String? {
      if (raw.isNullOrBlank()) return null
      val trimmed = raw.trim()
      if (SAFE_VIDEO_ID_REGEX.matches(trimmed)) return trimmed
      val match = EMBED_PATH_REGEX.find(trimmed)
      return match?.groupValues?.getOrNull(1)?.takeIf { SAFE_VIDEO_ID_REGEX.matches(it) }
    }

    fun formatTimestamp(seconds: Double): String {
      val totalSec = seconds.toLong().coerceAtLeast(0L)
      val hrs = totalSec / 3600L
      val mins = (totalSec % 3600L) / 60L
      val secs = totalSec % 60L
      return if (hrs > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hrs, mins, secs)
      } else {
        String.format(Locale.ROOT, "%d:%02d", mins, secs)
      }
    }
  }
}
