package com.example

import com.example.notifications.MovieCatalogNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MovieNotificationTest {

  private val sampleJson =
    """
    {
      "m1": {
        "title": "Old Movie",
        "description": "First upload",
        "posterUrl": "https://i.ibb.co/old-poster.jpg",
        "bannerUrl": "https://i.ibb.co/old-banner.jpg",
        "category": "Action",
        "year": "2024",
        "duration": "2h 10m",
        "createdAt": 1000
      },
      "m2": {
        "title": "New Release",
        "description": "Latest thriller",
        "posterUrl": "https://i.ibb.co/new-poster.jpg",
        "category": "Series",
        "year": "2026",
        "createdAt": 3000
      },
      "m3": {
        "title": "Newest Movie",
        "description": "Just uploaded",
        "posterUrl": "https://i.ibb.co/newest.jpg",
        "category": "Trending",
        "year": "2027",
        "createdAt": 5000
      }
    }
    """.trimIndent()

  @Test
  fun `parses movies sorted newest first with fallbacks`() {
    val movies = MovieCatalogNotifier.parseMoviesJson(sampleJson)
    assertEquals(3, movies.size)
    assertEquals("m3", movies[0].id)
    assertEquals("https://i.ibb.co/newest.jpg", movies[0].preferredBannerImageUrl)
    assertTrue(movies[1].isSeries)
    assertEquals("2024 • 2h 10m • Action", movies[2].buildSubtitle())
  }

  @Test
  fun `suppresses notifications on first launch and alerts only new movies afterwards`() {
    val movies = MovieCatalogNotifier.parseMoviesJson(sampleJson)

    val firstRun =
      MovieCatalogNotifier.findNewMoviesToNotify(
        movies = movies,
        previouslySeenIds = emptySet(),
        isInitialized = false,
      )
    assertTrue("First launch should never spam existing movies", firstRun.isEmpty())

    val subsequent =
      MovieCatalogNotifier.findNewMoviesToNotify(
        movies = movies,
        previouslySeenIds = setOf("m1"),
        isInitialized = true,
      )
    assertEquals(listOf("m3", "m2"), subsequent.map { it.id })
  }

  @Test
  fun `caps batch notification count to avoid tray flooding`() {
    val movies = MovieCatalogNotifier.parseMoviesJson(sampleJson)
    val capped =
      MovieCatalogNotifier.findNewMoviesToNotify(
        movies = movies,
        previouslySeenIds = emptySet(),
        isInitialized = true,
        maxPerBatch = 2,
      )
    assertEquals(2, capped.size)
    assertEquals(listOf("m3", "m2"), capped.map { it.id })
  }
}
