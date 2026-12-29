package com.example

import android.net.Uri
import com.example.shield.ShieldPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShieldPolicyTest {

  @Test
  fun `allows local assets Firebase CDN and Streamtape domains`() {
    val allowedUrls =
      listOf(
        "file:///android_asset/index.html",
        "about:blank",
        "https://movie-11040-default-rtdb.firebaseio.com/.json",
        "https://www.gstatic.com/firebasejs/10.12.2/firebase-app-compat.js",
        "https://cdn.tailwindcss.com",
        "https://unpkg.com/lucide@latest",
        "https://i.ibb.co/example/poster.jpg",
        "https://imgbb.com/sample",
        "https://streamtape.com/e/abc123/",
        "https://streamtape.to/e/abc123/",
        "https://streamtape.net/e/abc123/",
        "https://streamtape.xyz/e/abc123/",
        "https://cdn1.tapecontent.net/video.mp4",
        "https://strtape.cloud/e/abc123",
        "https://strcloud.link/e/abc123",
      )
    allowedUrls.forEach { url ->
      assertTrue("Expected allowed: $url", ShieldPolicy.isNavigationAllowed(Uri.parse(url)))
    }
  }

  @Test
  fun `blocks external ad redirects intents and Play Store links`() {
    val blockedUrls =
      listOf(
        "https://popads.net/pop.js",
        "https://tapeadsenjoyer.com/pop",
        "https://tapedisplay.com/banner",
        "https://random-ad-redirect.example/offer",
        "https://play.google.com/store/apps/details?id=com.spam",
        "intent://example.com#Intent;scheme=https;end",
        "market://details?id=com.spam",
        "tel:+15551234567",
      )
    blockedUrls.forEach { url ->
      assertFalse("Expected blocked: $url", ShieldPolicy.isNavigationAllowed(Uri.parse(url)))
    }
  }

  @Test
  fun `ad filter blocks aggressive pop-under scripts and Streamtape ad domains`() {
    val blockedAdRequests =
      listOf(
        "https://c1.popads.net/pop.js",
        "https://popcash.net/script.js",
        "https://srv.propellerads.com/tag.js",
        "https://syndication.exoclick.com/ads.js",
        "https://cdn.clickadu.com/banner.js",
        "https://www.adsterra.com/invoke.js",
        "https://tapeadsenjoyer.com/sdk.js",
        "https://tapedisplay.com/popup.js",
        "https://a.exdynsrv.com/ad-provider.js",
        "https://adsco.re/check",
        "https://streamtape.com/js/popunder.js",
        "https://streamtape.com/js/pops.js",
        "https://streamtape.com/preroll/banner.js",
      )
    blockedAdRequests.forEach { url ->
      assertTrue("Expected ad request blocked: $url", ShieldPolicy.isBlockedAdRequest(Uri.parse(url)))
    }

    val safeRequests =
      listOf(
        "https://streamtape.com/js/player.js",
        "https://abc.tapecontent.net/get_video?id=123",
        "https://www.gstatic.com/firebasejs/10.12.2/firebase-database-compat.js",
        "https://cdn.tailwindcss.com",
      )
    safeRequests.forEach { url ->
      assertFalse("Expected safe request spared: $url", ShieldPolicy.isBlockedAdRequest(Uri.parse(url)))
    }
  }

  @Test
  fun `safe mode spares video CDNs and mirror redirects while blocking ad domains`() {
    val streamtapeHeaders = mapOf("Referer" to "https://streamtape.com/e/abc123/")

    assertTrue(
      "Known Streamtape ad domain should be blocked",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://tapeadsenjoyer.com/pop.js"),
        streamtapeHeaders,
      ),
    )
    assertTrue(
      "Explicit popunder script path should be blocked",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://streamtape.com/js/popunder.js"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "Streamtape core player script should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://streamtape.com/js/player.min.js"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "tapecontent video CDN should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://s1.tapecontent.net/get_video?id=xyz"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "tapedata video CDN should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://s1.tapedata.net/get_video?id=xyz"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "Range-requested video stream on mirror host should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://video-mirror.example/stream"),
        streamtapeHeaders + ("Range" to "bytes=0-1024"),
      ),
    )
    assertFalse(
      "Core player CDN (jsdelivr) should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://cdn.jsdelivr.net/npm/plyr@3/dist/plyr.js"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "Unlisted video CDN probe request should not be broken by safe mode",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://cdn-video-node.example/probe"),
        streamtapeHeaders,
      ),
    )
    assertFalse(
      "Movie poster image from app page should stay allowed",
      ShieldPolicy.shouldBlockResource(
        Uri.parse("https://image.tmdb.org/t/p/w500/poster.jpg"),
        mapOf("Referer" to "file:///android_asset/index.html", "Accept" to "image/webp,*/*"),
      ),
    )
  }

  @Test
  fun `strips WebView markers from Chrome user agent`() {
    val raw =
      "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UP1A; wv) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
    val cleaned = ShieldPolicy.buildMobileChromeUserAgent(raw)
    assertFalse("Should remove ; wv token", cleaned.contains("; wv"))
    assertFalse("Should remove Version/ token", cleaned.contains("Version/4.0"))
    assertTrue("Should preserve Chrome version", cleaned.contains("Chrome/131.0.6778.135"))
  }
}
