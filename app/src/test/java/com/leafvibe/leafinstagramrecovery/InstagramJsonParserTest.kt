package com.leafvibe.leafinstagramrecovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramJsonParserTest {
    @Test fun parsesFlatAndNestedVariantsAndShortcodes() {
        val json = """{"items":[{"title":"Muscu","caption":"Séance","owner":{"username":"leaf"},"category":"Sport","href":"https://www.instagram.com/reels/ABCdef12345/"},{"shortcode":"ZXcvBNm9876","folder":"Cuisine"},{"url":"https://www.instagram.com/tv/LMNopq12345/"}]}"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(3, result.entries.size)
        assertEquals("Muscu", result.entries.first().title)
        assertEquals("leaf", result.entries.first().author)
        assertEquals("Sport", result.entries.first().categories.first())
        assertTrue(result.entries.any { it.mediaType == "tv" })
    }

    @Test fun deduplicatesShortcodesAndCountsInvalidInstagramUrls() {
        val json = """[{"url":"https://www.instagram.com/reel/ABCdef12345/"},{"permalink":"https://instagram.com/reel/ABCdef12345/"},{"url":"https://instagram.com/reel/"}]"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(1, result.entries.size)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.invalidCount)
    }

    @Test fun countsNonInstagramLinksAndBadShortcodesAsInvalid() {
        val json = """[
            {"url":"https://example.com/video/123","title":"Pas Instagram"},
            {"url":"https://www.youtube.com/watch?v=abc"},
            {"shortcode":"!!"},
            {"url":"https://www.instagram.com/reel/ABCdef12345/"}
        ]"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(1, result.entries.size)
        assertEquals(3, result.invalidCount)
    }

    @Test fun shortcodeOnlyUsesDeclaredMediaType() {
        val json = """[{"shortcode":"ABCdef12345","media_type":"p"},{"shortcode":"ZXcvBNm9876","type":"igtv"}]"""
        val result = InstagramJsonParser.parse(json)
        assertEquals("p", result.entries[0].mediaType)
        assertEquals("tv", result.entries[1].mediaType)
        assertEquals("https://www.instagram.com/p/ABCdef12345/", result.entries[0].permalink)
    }

    @Test fun exportThenReimportPreservesPersonalClassification() {
        val original = InstagramLibraryItem(
            shortcode = "ABCdef12345",
            permalink = "https://www.instagram.com/reel/ABCdef12345/",
            mediaType = "reel",
            title = "Muscu motivation",
            caption = "Légende d'origine",
            description = "Ce qu'on apprend : la régularité.",
            author = "musculationsimple",
            createdAt = "2025-03-01T10:00:00Z",
            tags = listOf("muscu", "mental"),
            thumbnail = "https://example.com/cover.jpg",
            categories = listOf("Muscu [Motivation]", "Mental Fort"),
            notes = "À revoir le dimanche",
            favorite = true,
            watched = true
        )
        val exported = LibraryExport.toJson(listOf(original))
        val reimported = InstagramJsonParser.parse(exported)
        assertEquals(1, reimported.entries.size)
        assertEquals(0, reimported.invalidCount)
        val item = reimported.entries.first()
        assertEquals(original.title, item.title)
        assertEquals(original.caption, item.caption)
        assertEquals(original.description, item.description)
        assertEquals(original.author, item.author)
        assertEquals(original.categories, item.categories)
        assertEquals(original.tags.toSet(), item.tags.toSet())
        assertEquals(original.notes, item.notes)
        assertTrue(item.favorite)
        assertTrue(item.watched)
    }

    @Test fun mergeNeverErasesKnownFieldsWithEmptyOnes() {
        val existing = InstagramLibraryItem(
            shortcode = "ABCdef12345", permalink = "https://www.instagram.com/reel/ABCdef12345/",
            mediaType = "reel", title = "Titre connu", description = "Description connue",
            author = "auteur", categories = listOf("Sport"), notes = "Ma note",
            favorite = true, watched = true, tags = listOf("muscu")
        )
        val sparseReimport = InstagramLibraryItem(
            shortcode = "ABCdef12345", permalink = "https://www.instagram.com/reel/ABCdef12345/",
            mediaType = "reel", categories = listOf("À classer")
        )
        val merged = LibraryMerge.merge(existing, sparseReimport)
        assertEquals("Titre connu", merged.title)
        assertEquals("Description connue", merged.description)
        assertEquals("auteur", merged.author)
        assertEquals("Ma note", merged.notes)
        assertTrue(merged.favorite)
        assertTrue(merged.watched)
        assertTrue("Sport" in merged.categories)
        assertEquals(listOf("muscu"), merged.tags)
    }

    @Test fun collectionNameBecomesCategoryWithoutLeakingAsTitle() {
        val json = """{"collections":[{"name":"Mental Fort","items":[
            {"url":"https://www.instagram.com/reel/ABCdef12345/","caption":"Discipline #mental"},
            {"url":"https://www.instagram.com/reel/ZXcvBNm9876/"}
        ]}]}"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(2, result.entries.size)
        assertTrue(result.entries.all { it.categories == listOf("Mental Fort") })
        assertTrue(result.entries.all { it.title != "Mental Fort" })
        assertTrue("mental" in result.entries.first().tags)
    }

    @Test fun numericDatesAndNestedThumbnailAreUnderstood() {
        val json = """[{"url":"https://www.instagram.com/reel/ABCdef12345/",
            "timestamp":1740000000,
            "thumbnail":{"url":"https://example.com/cover.jpg"},
            "owner":{"full_name":"Leaf Coach"}}]"""
        val item = InstagramJsonParser.parse(json).entries.first()
        assertTrue(item.createdAt.startsWith("2025-"))
        assertEquals("https://example.com/cover.jpg", item.thumbnail)
        assertEquals("Leaf Coach", item.author)
    }

    @Test fun searchNormalizationIgnoresAccentsAndCase() {
        assertEquals("categorie", InstagramJsonParser.normalizeForSearch("Catégorie"))
        assertTrue(
            InstagramJsonParser.normalizeForSearch("MUSCU")
                .contains(InstagramJsonParser.normalizeForSearch("muscu"))
        )
    }

    @Test fun advancedSearchMatchesPrefixesTokensAndRanksTitleFirst() {
        val muscu = InstagramLibraryItem(
            shortcode = "AAAAAAAAAAA", permalink = "", mediaType = "reel",
            title = "Musculation motivation", author = "coach",
            categories = listOf("Sport"), description = "Séance complète"
        )
        val autre = InstagramLibraryItem(
            shortcode = "BBBBBBBBBBB", permalink = "", mediaType = "reel",
            title = "Cuisine rapide", description = "On parle aussi de musculation"
        )
        val results = LibrarySearch.filterAndRank(listOf(autre, muscu), "muscu")
        assertEquals(listOf("AAAAAAAAAAA", "BBBBBBBBBBB"), results.map { it.shortcode })
        // Jetons ET : les deux mots doivent correspondre.
        assertEquals(
            listOf("AAAAAAAAAAA"),
            LibrarySearch.filterAndRank(listOf(autre, muscu), "muscu coach").map { it.shortcode }
        )
        assertTrue(LibrarySearch.filterAndRank(listOf(muscu), "introuvable").isEmpty())
        val suggestions = LibrarySearch.suggestions(listOf(muscu), listOf("Sport"), "mus")
        assertTrue(suggestions.any { it.contains("Musculation") })
    }

    @Test fun handlesTenThousandEntries() {
        val json = buildString {
            append("[")
            repeat(10_000) { index ->
                if (index > 0) append(",")
                append("""{"shortcode":"Code""")
                    .append(index.toString().padStart(7, '0'))
                    .append("""","title":"Entrée $index"}""")
            }
            append("]")
        }
        val result = InstagramJsonParser.parse(json)
        assertEquals(10_000, result.entries.size)
    }

    @Test fun savedPostsExportFillsAuthorAutomatically() {
        // Format réel saved_posts.json : title = username, lien dans string_map_data.
        val json = """{"saved_saved_media":[
            {"title":"musculationsimple","string_map_data":{
                "Saved on":{"href":"https://www.instagram.com/reel/ABCdef12345/","timestamp":1740000000}}},
            {"title":"coach.leaf","string_map_data":{
                "Saved on":{"href":"https://www.instagram.com/reel/ZXcvBNm9876/","timestamp":1740001000}}}
        ]}"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(2, result.entries.size)
        assertEquals("musculationsimple", result.entries[0].author)
        assertEquals("coach.leaf", result.entries[1].author)
        assertTrue(result.entries[0].createdAt.startsWith("2025-"))
        // Jamais le même nom générique répété : replis distincts par auteur.
        assertTrue(result.entries[0].displayTitle.contains("musculationsimple"))
        assertTrue(result.entries[1].displayTitle.contains("coach.leaf"))
        assertEquals("@musculationsimple", result.entries[0].displayAuthor)
    }

    @Test fun savedCollectionsExportFillsPlaylistAutomatically() {
        val json = """{"saved_saved_collections":[
            {"title":"Mental Fort","string_list_data":[
                {"href":"https://www.instagram.com/reel/ABCdef12345/","timestamp":1740000000},
                {"href":"https://www.instagram.com/reel/ZXcvBNm9876/","timestamp":1740001000}]}
        ]}"""
        val result = InstagramJsonParser.parse(json)
        assertEquals(2, result.entries.size)
        assertTrue(result.entries.all { it.categories == listOf("Mental Fort") })
        assertTrue(result.entries.all { it.title != "Mental Fort" })
    }

    @Test fun captionAuthorThumbnailAndDescriptionAreAutomatic() {
        val json = """[{"url":"https://www.instagram.com/reel/ABCdef12345/",
            "caption":{"text":"La régularité bat la motivation #mental"},
            "owner":{"username":"leafcoach"},
            "image_versions2":{"candidates":[{"url":"https://example.com/cover.jpg"}]},
            "taken_at_timestamp":1740000000}]"""
        val item = InstagramJsonParser.parse(json).entries.first()
        assertEquals("leafcoach", item.author)
        assertTrue(item.caption.startsWith("La régularité"))
        assertEquals(item.caption, item.description)
        assertEquals(item.caption, item.displayDescription)
        assertTrue(item.displayTitle.startsWith("La régularité"))
        assertEquals("https://example.com/cover.jpg", item.thumbnail)
        assertTrue("mental" in item.tags)
        assertEquals("", item.notes)
    }

    @Test fun fallbackTitlesAreDistinctAndNeverGeneric() {
        val a = InstagramLibraryItem(
            shortcode = "AAAAAAAAAAA", permalink = "", mediaType = "reel",
            author = "alice", categories = listOf("Sport")
        )
        val b = InstagramLibraryItem(
            shortcode = "BBBBBBBBBBB", permalink = "", mediaType = "reel",
            author = "bob", categories = listOf("Cuisine")
        )
        val bare = InstagramLibraryItem(
            shortcode = "CCCCCCCCCCC", permalink = "", mediaType = "reel"
        )
        assertTrue(a.displayTitle != b.displayTitle)
        assertTrue(bare.displayTitle.contains("CCCCCCCC"))
        assertEquals("Auteur non indiqué dans le JSON", bare.displayAuthor)
        assertTrue(LibraryDisplay.fallbackHue(a) != LibraryDisplay.fallbackHue(b) ||
            a.displayTitle != b.displayTitle)
    }

    @Test fun denseGridColumnsFollowWidthAndOrientation() {
        assertEquals(3, LibraryDisplay.gridColumns(320))
        assertEquals(4, LibraryDisplay.gridColumns(411))
        assertEquals(6, LibraryDisplay.gridColumns(800))
        assertEquals(8, LibraryDisplay.gridColumns(1024))
        assertEquals(10, LibraryDisplay.gridColumns(1600))
    }

    @Test fun localVideoExportRoundTripKeepsSourceType() {
        val local = InstagramLibraryItem(
            shortcode = "local:0123456789abcdef",
            permalink = "", mediaType = "local", title = "Ma vidéo",
            categories = listOf("Sport"), sourceType = LibrarySourceType.LOCAL,
            localUri = "/data/user/0/app/files/local_videos/abc.mp4"
        )
        val reimported = InstagramJsonParser.parse(LibraryExport.toJson(listOf(local)))
        assertEquals(1, reimported.entries.size)
        assertTrue(reimported.entries.first().isLocal)
        assertEquals(local.localUri, reimported.entries.first().localUri)
        assertFalse(reimported.entries.first().permalink.contains("instagram"))
    }
}
