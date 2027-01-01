package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.net.HttpURLConnection
import java.net.URL

/**
 * Builds and dispatches rich cinema-style BigPicture notifications with movie name, metadata,
 * thumbnail poster, wide banner artwork, and a Watch Now deep-link action.
 */
object MovieNotificationHelper {

  const val CHANNEL_ID = "streamflix_new_releases"
  const val EXTRA_MOVIE_ID = "extra_movie_id"

  private const val TAG = "StreamFlixNotify"
  private const val MAX_BANNER_WIDTH = 1024
  private const val MAX_THUMB_SIZE = 256
  private const val IMAGE_TIMEOUT_MS = 8_000

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return

    val channel =
      NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.notification_channel_name),
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = context.getString(R.string.notification_channel_description)
        enableVibration(true)
        enableLights(true)
        lightColor = Color.RED
        setShowBadge(true)
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        setSound(soundUri, audioAttrs)
      }
    manager.createNotificationChannel(channel)
  }

  fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  fun showNewMovieNotification(context: Context, movie: MovieNotificationItem) {
    if (!hasNotificationPermission(context)) return
    ensureChannel(context)

    val notificationId = movie.id.hashCode() and 0x7FFFFFFF
    val openIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_MOVIE_ID, movie.id)
      }
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        notificationId,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val bannerBitmap = downloadScaledBitmap(movie.preferredBannerImageUrl, MAX_BANNER_WIDTH)
    val thumbBitmap =
      if (movie.preferredThumbnailUrl == movie.preferredBannerImageUrl && bannerBitmap != null) {
        scaleBitmapToMax(bannerBitmap, MAX_THUMB_SIZE)
      } else {
        downloadScaledBitmap(movie.preferredThumbnailUrl, MAX_THUMB_SIZE)
      }

    val badgeText =
      context.getString(
        if (movie.isSeries) R.string.notification_badge_series else R.string.notification_badge_movie
      )
    val subtitle = movie.buildSubtitle()
    val accentColor = ContextCompat.getColor(context, R.color.streamflix_accent)

    val builder =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_streamflix)
        .setColor(accentColor)
        .setSubText(badgeText)
        .setContentTitle(movie.title)
        .setContentText(subtitle)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setDefaults(NotificationCompat.DEFAULT_ALL)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .addAction(
          R.drawable.ic_stat_streamflix,
          context.getString(R.string.notification_action_watch),
          pendingIntent,
        )

    if (thumbBitmap != null) {
      builder.setLargeIcon(thumbBitmap)
    }

    if (bannerBitmap != null) {
      val style =
        NotificationCompat.BigPictureStyle()
          .bigPicture(bannerBitmap)
          .bigLargeIcon(null as Bitmap?)
          .setBigContentTitle(movie.title)
          .setSummaryText(subtitle)
      builder.setStyle(style)
    } else if (movie.description.isNotBlank()) {
      builder.setStyle(
        NotificationCompat.BigTextStyle()
          .setBigContentTitle(movie.title)
          .bigText(movie.description)
          .setSummaryText(subtitle)
      )
    }

    runCatching {
      NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }.onFailure { err ->
      Log.w(TAG, "Failed to post notification for ${movie.id}: ${err.message}")
    }
  }

  private fun downloadScaledBitmap(url: String, maxDimension: Int): Bitmap? {
    if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
      return null
    }
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
      conn.connectTimeout = IMAGE_TIMEOUT_MS
      conn.readTimeout = IMAGE_TIMEOUT_MS
      conn.instanceFollowRedirects = true
      conn.setRequestProperty(
        "User-Agent",
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
      )
      conn.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
      if (conn.responseCode !in 200..299) return null

      val rawBytes = conn.inputStream.use { it.readBytes() }
      if (rawBytes.isEmpty()) return null

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
      val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)

      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
      scaleBitmapToMax(decoded, maxDimension)
    } catch (t: Throwable) {
      Log.d(TAG, "Poster download skipped for $url: ${t.message}")
      null
    } finally {
      runCatching { conn?.disconnect() }
    }
  }

  private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    var sample = 1
    while (width / sample > maxDim * 2 || height / sample > maxDim * 2) {
      sample *= 2
    }
    return sample
  }

  private fun scaleBitmapToMax(source: Bitmap, maxDim: Int): Bitmap {
    val maxSide = maxOf(source.width, source.height)
    if (maxSide <= maxDim) return source
    val scale = maxDim.toFloat() / maxSide.toFloat()
    val targetW = (source.width * scale).toInt().coerceAtLeast(1)
    val targetH = (source.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, targetW, targetH, true)
  }
}
