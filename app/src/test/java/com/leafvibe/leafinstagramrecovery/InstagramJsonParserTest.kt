package com.leafvibe.leafinstagramrecovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramJsonParserTest {
    @Test fun parsesFlatAndNestedVariantsAndShortcodes() {
        val json="""{"items":[{"title":"Muscu","caption":"Séance","owner":{"username":"leaf"},"category":"Sport","href":"https://www.instagram.com/reels/ABCdef12345/"},{"shortcode":"ZXcvBNm9876","folder":"Cuisine"},{"url":"https://www.instagram.com/tv/LMNopq12345/"}]}"""
        val result=InstagramJsonParser.parse(json)
        assertEquals(3,result.entries.size)
        assertEquals("Muscu",result.entries.first().title)
        assertEquals("leaf",result.entries.first().author)
        assertEquals("Sport",result.entries.first().categories.first())
        assertTrue(result.entries.any { it.mediaType=="tv" })
    }

    @Test fun deduplicatesShortcodesAndCountsInvalidInstagramUrls() {
        val json="""[{"url":"https://www.instagram.com/reel/ABCdef12345/"},{"permalink":"https://instagram.com/reel/ABCdef12345/"},{"url":"https://instagram.com/reel/"}]"""
        val result=InstagramJsonParser.parse(json)
        assertEquals(1,result.entries.size)
        assertEquals(1,result.duplicateCount)
        assertEquals(1,result.invalidCount)
    }

    @Test fun searchNormalizationIgnoresAccentsAndCase() {
        assertEquals("categorie",InstagramJsonParser.normalizeForSearch("Catégorie"))
        assertTrue(InstagramJsonParser.normalizeForSearch("MUSCU").contains(InstagramJsonParser.normalizeForSearch("muscu")))
    }

    @Test fun handlesTenThousandEntries() {
        val json=buildString {
            append("[")
            repeat(10_000) { index ->
                if(index>0) append(",")
                append("""{"shortcode":"Code""").append(index.toString().padStart(7,'0')).append("""","title":"Entrée $index"}""")
            }
            append("]")
        }
        val result=InstagramJsonParser.parse(json)
        assertEquals(10_000,result.entries.size)
    }
}
