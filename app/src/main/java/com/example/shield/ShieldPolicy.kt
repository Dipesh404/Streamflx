package com.example.shield

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Safe-mode Brave-like shield that blocks pop-ups, external redirects, and known aggressive ad
 * networks without breaking Streamtape player initialization, video CDN redirects, or playback.
 */
object ShieldPolicy {

  const val ASSET_ENTRY_URL = "file:///android_asset/index.html"

  private const val FALLBACK_CHROME_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 " +
      "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

  /**
   * Wildcard rule for WebViewCompat.addDocumentStartJavaScript so the shield covers all current and
   * future Streamtape mirror domains. The script itself immediately exits on window.top so
   * index.html and Firebase are never modified.
   */
  val EMBED_SHIELD_ORIGIN_RULES: Set<String> = setOf("*")

  /**
   * Explicit HTTPS origin rules for the resume-playback WebMessageListener so Chromium never
   * attaches the IPC message port to file://, about:blank, Cloudflare, or ad iframes.
   */
  val RESUME_BRIDGE_ORIGIN_RULES: Set<String> =
    setOf(
      "https://streamtape.com",
      "https://*.streamtape.com",
      "https://streamtape.to",
      "https://*.streamtape.to",
      "https://streamtape.net",
      "https://*.streamtape.net",
      "https://streamtape.xyz",
      "https://*.streamtape.xyz",
      "https://streamtape.site",
      "https://*.streamtape.site",
      "https://streamtape.cc",
      "https://*.streamtape.cc",
      "https://streamtape.cloud",
      "https://*.streamtape.cloud",
      "https://streamtape.tech",
      "https://*.streamtape.tech",
      "https://streamtape.fun",
      "https://*.streamtape.fun",
      "https://streamtape.co",
      "https://*.streamtape.co",
      "https://streamta.pe",
      "https://*.streamta.pe",
      "https://stape.fun",
      "https://*.stape.fun",
      "https://stape.me",
      "https://*.stape.me",
      "https://stape.ws",
      "https://*.stape.ws",
      "https://strtpe.link",
      "https://*.strtpe.link",
      "https://strtape.cloud",
      "https://*.strtape.cloud",
      "https://strcloud.link",
      "https://*.strcloud.link",
      "https://strtapeadblock.club",
      "https://*.strtapeadblock.club",
      "https://strtapeadblock.me",
      "https://*.strtapeadblock.me",
      "https://adblockstrtape.link",
      "https://*.adblockstrtape.link",
      "https://adblockstrtech.link",
      "https://*.adblockstrtech.link",
      "https://adblocktape.wiki",
      "https://*.adblocktape.wiki",
      "https://antiadtape.com",
      "https://*.antiadtape.com",
      "https://noblocktape.com",
      "https://*.noblocktape.com",
      "https://watchadsontape.com",
      "https://*.watchadsontape.com",
      "https://streamadblocker.xyz",
      "https://*.streamadblocker.xyz",
    )

  private val STREAMTAPE_DOMAINS: Set<String> =
    setOf(
      "streamtape.com",
      "streamtape.to",
      "streamtape.net",
      "streamtape.xyz",
      "streamtape.site",
      "streamtape.cc",
      "streamtape.cloud",
      "streamtape.tech",
      "streamtape.fun",
      "streamtape.co",
      "streamta.pe",
      "stape.fun",
      "stape.me",
      "stape.ws",
      "strtpe.link",
      "tapecontent.net",
      "tapedata.net",
      "tapecdn.net",
      "strtape.cloud",
      "strcloud.link",
      "strtapeadblock.club",
      "strtapeadblock.me",
      "adblockstrtape.link",
      "adblockstrtech.link",
      "adblocktape.wiki",
      "antiadtape.com",
      "noblocktape.com",
      "watchadsontape.com",
      "streamadblocker.xyz",
    )

  private val ALLOWED_APP_DOMAINS: Set<String> =
    setOf(
      // Firebase
      "firebaseio.com",
      "googleapis.com",
      "gstatic.com",
      "firebaseapp.com",
      "firebasestorage.app",
      // App CDN assets
      "tailwindcss.com",
      "unpkg.com",
      "imgbb.com",
      "i.ibb.co",
    )

  private val ALLOWED_NAVIGATION_DOMAINS: Set<String> = ALLOWED_APP_DOMAINS + STREAMTAPE_DOMAINS

  /**
   * Known aggressive pop-under, redirect, push-ad, and Streamtape ad-network domains only.
   * Deliberately excludes Streamtape player domains and all video CDNs (tapecontent.net, etc.).
   */
  private val BLOCKED_AD_DOMAINS: Set<String> =
    setOf(
      // Classic pop-under / aggressive ad networks
      "popads.net",
      "popcash.net",
      "propellerads.com",
      "exoclick.com",
      "exosrv.com",
      "exdynsrv.com",
      "clickadu.com",
      "adsterra.com",
      // Streamtape rotating ad / pop-under / push networks
      "tapeadsenjoyer.com",
      "tapeadvertisement.com",
      "stapeads.com",
      "tapedisplay.com",
      "monetag.com",
      "propu.sh",
      "dolohen.com",
      "deloton.com",
      "adsco.re",
      "adscore.com",
      "tsyndicate.com",
      "tsndr.com",
      "pemsrv.com",
      "realsrv.com",
      "magsrv.com",
      "juicyads.com",
      "trafficjunky.net",
      "trafficstars.com",
      "hilltopads.net",
      "clickaine.com",
      "clksite.com",
      "clkrev.com",
      "highperformanceformat.com",
      "highrevenuegate.com",
      "effectivegatecpm.com",
      "onclickalgo.com",
      "onclickmax.com",
      "onclkds.com",
      "onclickprediction.com",
      "onclickperformance.com",
      "admaven.com",
      "ad-maven.com",
      "adcash.com",
      "adskeeper.com",
      "adspyglass.com",
      "betteradsystem.com",
      "bidvertiser.com",
      "bidgear.com",
      "acscdn.com",
      "al5sm.com",
      "notifpush.com",
      "pushame.com",
      "pushub.net",
      "pushwhy.com",
      "xlirdr.com",
      "xlviirdr.com",
      "xlviiirdr.com",
      "mnaspm.com",
      "mgid.com",
      "taboola.com",
      "outbrain.com",
      "revcontent.com",
      "googlesyndication.com",
      "doubleclick.net",
      "googleadservices.com",
      "adservice.google.com",
      "criteo.com",
      "pubmatic.com",
      "rubiconproject.com",
      "histats.com",
      "statcounter.com",
      // Common ad-redirect landing / betting / cam popups
      "stripchat.com",
      "chaturbate.com",
      "livejasmin.com",
      "bongacams.com",
      "1xbet.com",
      "melbet.com",
      "mostbet.com",
      "betwinner.com",
      "parimatch.com",
      "stake.com",
    )

  /** Explicit pop-under / VAST ad script path patterns only (never generic player paths). */
  private val BLOCKED_AD_PATH_PATTERNS: List<String> =
    listOf(
      "/popunder",
      "/pop-under",
      "/clickunder",
      "/pops.js",
      "/pop.js",
      "/ad-provider",
      "/adprovider",
      "/tapeads",
      "/vast.xml",
      "/vast/",
      "/interstitial",
      "/preroll",
      "/pre-roll",
      "/push-notification",
      "/sw-check-permissions",
    )

  private val VIDEO_EXTENSIONS: Set<String> =
    setOf(".mp4", ".m3u8", ".ts", ".webm", ".mkv", ".m4s", ".vtt", ".srt", ".aac", ".m4a")

  /**
   * Returns true if the requested navigation URI is allowed inside the app WebView. Blocks
   * external redirects, ad links, Play Store links, intent://, market://, and unknown domains.
   */
  fun isNavigationAllowed(uri: Uri?): Boolean {
    if (uri == null) return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false

    if (scheme == "file") return true
    if (scheme == "about" && uri.schemeSpecificPart == "blank") return true
    if (scheme != "http" && scheme != "https") return false

    val host = normalizeHost(uri.host) ?: return false
    if (matchesDomainList(host, BLOCKED_AD_DOMAINS)) return false
    return matchesDomainList(host, ALLOWED_NAVIGATION_DOMAINS) || isStreamtapeMirrorHost(host)
  }

  /**
   * Safe-mode subresource filter: blocks known aggressive pop-under/ad domains and explicit
   * pop-under script paths, while always sparing Streamtape player scripts, video CDNs, Range
   * requests, Firebase, and movie posters so playback never breaks or triggers "Client blocked!".
   */
  fun shouldBlockResource(
    uri: Uri?,
    requestHeaders: Map<String, String>? = null,
  ): Boolean {
    if (uri == null) return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme != "http" && scheme != "https") return false

    val host = normalizeHost(uri.host) ?: return false
    val pathLower = uri.encodedPath?.lowercase(Locale.ROOT).orEmpty()

    // Rule 1: Never block Firebase/app domains or video CDNs
    if (matchesDomainList(host, ALLOWED_APP_DOMAINS)) return false
    if (
      host == "tapecontent.net" ||
        host.endsWith(".tapecontent.net") ||
        host == "tapedata.net" ||
        host.endsWith(".tapedata.net") ||
        host == "tapecdn.net" ||
        host.endsWith(".tapecdn.net")
    ) {
      return false
    }

    // Rule 2: Never block video/audio media streams or Range requests
    val accept = getHeaderIgnoreCase(requestHeaders, "Accept")?.lowercase(Locale.ROOT).orEmpty()
    val hasRange = getHeaderIgnoreCase(requestHeaders, "Range") != null
    val isVideoOrAudio =
      hasRange ||
        accept.contains("video/") ||
        accept.contains("audio/") ||
        VIDEO_EXTENSIONS.any { pathLower.endsWith(it) }
    if (isVideoOrAudio) return false

    // Rule 3: Block known aggressive ad / pop-under / tracker domains
    if (matchesDomainList(host, BLOCKED_AD_DOMAINS)) return true

    // Rule 4: Block explicit pop-under / VAST script paths
    if (BLOCKED_AD_PATH_PATTERNS.any { pathLower.contains(it) }) return true

    return false
  }

  /** Backward-compatible helper used for simple URL checks without headers. */
  fun isBlockedAdRequest(uri: Uri?): Boolean = shouldBlockResource(uri, null)

  /**
   * Returns a benign empty 200 OK response matching the requested resource type (with a valid 1x1
   * transparent GIF for blocked images) so player checks do not trigger load errors.
   */
  fun createEmptyBlockedResponse(
    uri: Uri?,
    requestHeaders: Map<String, String>? = null,
  ): WebResourceResponse {
    val pathLower = uri?.encodedPath?.lowercase(Locale.ROOT).orEmpty()
    val accept = getHeaderIgnoreCase(requestHeaders, "Accept")?.lowercase(Locale.ROOT).orEmpty()

    val isImage = accept.contains("image/")
    val mimeType =
      when {
        pathLower.endsWith(".js") || accept.contains("javascript") -> "application/javascript"
        pathLower.endsWith(".css") || accept.contains("text/css") -> "text/css"
        accept.contains("text/html") -> "text/html"
        isImage -> "image/gif"
        else -> "text/plain"
      }

    val payload = if (isImage && mimeType == "image/gif") TRANSPARENT_GIF_BYTES else EMPTY_BYTES

    return WebResourceResponse(
      mimeType,
      "utf-8",
      200,
      "OK",
      mapOf(
        "Cache-Control" to "no-store",
        "Access-Control-Allow-Origin" to "*",
      ),
      ByteArrayInputStream(payload),
    )
  }

  private val EMPTY_BYTES = ByteArray(0)

  // Valid 1x1 transparent GIF (avoids Chromium decoder errors on blocked ad images)
  private val TRANSPARENT_GIF_BYTES =
    byteArrayOf(
      0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
      0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
      0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00,
      0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00,
      0x00, 0x02, 0x02, 0x44, 0x01, 0x00, 0x3B,
    )

  /**
   * Removes the WebView `; wv` and `Version/X.Y` markers so Streamtape recognizes the client as a
   * standard mobile Chrome browser while preserving the real device Chromium version.
   */
  fun buildMobileChromeUserAgent(defaultUserAgent: String?): String {
    if (defaultUserAgent.isNullOrBlank()) return FALLBACK_CHROME_USER_AGENT
    return defaultUserAgent
      .replace(Regex(";\\s*wv(?=\\)|;)"), "")
      .replace(Regex("\\bVersion/\\d+(?:\\.\\d+)*\\s*"), "")
      .replace(Regex("\\s{2,}"), " ")
      .trim()
  }

  private fun isStreamtapeMirrorHost(host: String): Boolean {
    if (BLOCKED_AD_DOMAINS.any { host == it || host.endsWith(".$it") }) return false
    if (host.contains("tapeads") || host.contains("stapeads") || host.contains("tapedisplay")) {
      return false
    }
    return host.contains("streamtape") ||
      host.contains("strtape") ||
      host.contains("strcloud") ||
      host.contains("tapedata") ||
      host.contains("tapecdn") ||
      host.contains("adblockstr") ||
      host.contains("watchadsontape") ||
      host.contains("streamadblocker") ||
      host.contains("antiadtape")
  }

  private fun getHeaderIgnoreCase(headers: Map<String, String>?, name: String): String? {
    if (headers.isNullOrEmpty()) return null
    return headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
  }

  private fun normalizeHost(rawHost: String?): String? {
    val host = rawHost?.lowercase(Locale.ROOT)?.trimEnd('.')
    return if (host.isNullOrBlank()) null else host
  }

  private fun matchesDomainList(host: String, domains: Set<String>): Boolean =
    domains.any { domain -> host == domain || host.endsWith(".$domain") }
}
