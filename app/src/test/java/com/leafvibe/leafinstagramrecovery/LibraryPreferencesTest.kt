package com.leafvibe.leafinstagramrecovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPreferencesTest {
    @Test
    fun defaultsOpenLibrary() {
        val prefs = LibraryPreferences()
        assertEquals(LibraryPage.BIBLIOTHEQUE, prefs.defaultPage)
        assertEquals(3, LibraryPage.values().size)
    }

    @Test
    fun preferencesRoundTrip() {
        val prefs = LibraryPreferences(
            defaultPage = LibraryPage.ACCUEIL,
            gridDensity = GridDensity.COMPACTE,
            showTileLabels = false,
            showFeedDescription = false,
            feedOrder = FeedOrder.ALEATOIRE,
            rotationMode = RotationMode.PAYSAGE,
            autoplayLocalVideos = false
        )
        assertEquals(prefs, LibraryPreferences.fromMap(prefs.toMap()))
    }

    @Test
    fun invalidPreferencesFallBackSafely() {
        val prefs = LibraryPreferences.fromMap(
            mapOf(
                LibraryPreferences.KEY_DEFAULT_PAGE to "inconnue",
                LibraryPreferences.KEY_GRID_DENSITY to "???",
                LibraryPreferences.KEY_FEED_ORDER to "",
                LibraryPreferences.KEY_ROTATION to "diagonale",
                LibraryPreferences.KEY_TILE_LABELS to "oui"
            )
        )
        assertEquals(LibraryPage.BIBLIOTHEQUE, prefs.defaultPage)
        assertEquals(GridDensity.NORMALE, prefs.gridDensity)
        assertEquals(FeedOrder.RECENTS, prefs.feedOrder)
        assertEquals(RotationMode.SYSTEME, prefs.rotationMode)
        assertTrue(prefs.showTileLabels)
    }

    @Test
    fun gridDensityChangesColumns() {
        val normal = LibraryPreferences().gridColumns(400)
        val compact = LibraryPreferences(gridDensity = GridDensity.COMPACTE).gridColumns(400)
        val large = LibraryPreferences(gridDensity = GridDensity.GRANDE).gridColumns(400)
        assertEquals(normal + 1, compact)
        assertEquals(normal - 1, large)
        assertTrue(LibraryPreferences(gridDensity = GridDensity.COMPACTE).gridColumns(1400) <= 12)
        assertTrue(LibraryPreferences(gridDensity = GridDensity.GRANDE).gridColumns(320) >= 2)
    }

    @Test
    fun homeFeedCategoryFilter() {
        assertNull(HomeFeedFilter.categoryOrNull(HomeFeedFilter.ALL))
        assertNull(HomeFeedFilter.categoryOrNull(""))
        assertEquals("Muscu", HomeFeedFilter.categoryOrNull("Muscu"))
        assertEquals(
            "Favoris",
            HomeFeedFilter.sortFor(FeedOrder.FAVORIS)
        )
        assertFalse(HomeFeedFilter.sortFor(FeedOrder.ALEATOIRE).isBlank())
    }
}
