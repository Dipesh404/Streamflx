package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.playback.PlaybackProgressStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackProgressTest {

  private lateinit var store: PlaybackProgressStore

  @Before
  fun setUp() {
    store = PlaybackProgressStore(ApplicationProvider.getApplicationContext())
    store.clearAll()
  }

  @Test
  fun `saves and restores playback position keyed by streamtape id`() {
    assertTrue(store.savePosition("abc123XYZ", 754.5, 5400.0, nowMs = 10_000L))
    val saved = store.getPosition("https://streamtape.com/e/abc123XYZ/")
    assertNotNull(saved)
    assertEquals("abc123XYZ", saved!!.videoId)
    assertEquals(754.5, saved.positionSec, 0.01)
    assertEquals(5400.0, saved.durationSec, 0.01)
  }

  @Test
  fun `ignores short opening seeks and short ad clips`() {
    assertFalse(store.savePosition("movie01", 3.0, 3600.0))
    assertNull(store.getPosition("movie01"))

    assertFalse(store.savePosition("movie02", 8.0, 15.0))
    assertNull(store.getPosition("movie02"))
  }

  @Test
  fun `clears saved position when video is nearly finished`() {
    assertTrue(store.savePosition("movie03", 1200.0, 3600.0))
    assertNotNull(store.getPosition("movie03"))

    assertFalse(store.savePosition("movie03", 3590.0, 3600.0))
    assertNull(store.getPosition("movie03"))
  }

  @Test
  fun `formats resume timestamps cleanly`() {
    assertEquals("12:34", PlaybackProgressStore.formatTimestamp(754.0))
    assertEquals("1:02:05", PlaybackProgressStore.formatTimestamp(3725.0))
  }
}
