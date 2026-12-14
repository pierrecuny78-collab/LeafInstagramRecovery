package com.leafvibe.leafinstagramrecovery

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.CancellationException

data class InstagramLibraryItem(
    val shortcode: String,
    val permalink: String,
    val mediaType: String,
    val title: String = "",
    val caption: String = "",
    val author: String = "",
    val createdAt: String = "",
    val tags: List<String> = emptyList(),
    val thumbnail: String = "",
    val categories: List<String> = emptyList(),
    val notes: String = "",
    val favorite: Boolean = false,
    val watched: Boolean = false
)

data class InstagramImportPreview(
    val entries: List<InstagramLibraryItem>,
    val duplicateCount: Int,
    val invalidCount: Int,
    val detectedCategories: List<String>
)

object InstagramJsonParser {
    private val urlPattern = Regex("https?://(?:www\\.)?instagram\\.com/(reel|reels|p|tv)/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
    private val shortcodePattern = Regex("""^[A-Za-z0-9_-]{5,20}$""")
    private val aliases = mapOf(
        "title" to setOf("title","name","nom","titre"),
        "caption" to setOf("caption","text","description","legend","legende","content"),
        "author" to setOf("username","user_name","author","owner","account","profile"),
        "date" to setOf("created_at","timestamp","date","taken_at","publish_date"),
        "category" to setOf("category","collection","folder","album","group"),
        "tags" to setOf("tags","hashtags","labels"),
        "thumbnail" to setOf("thumbnail","thumbnail_url","cover","preview","image","display_url"),
        "url" to setOf("url","href","link","permalink","media_url","share_url"),
        "shortcode" to setOf("shortcode","code","media_code")
    )

    fun parse(json: String, defaultCategory: String = "À classer", cancelled: () -> Boolean = { false }): InstagramImportPreview {
        val root = JSONTokener(json).nextValue()
        val found = LinkedHashMap<String, InstagramLibraryItem>()
        var invalid = 0
        var duplicates = 0

        fun text(value: Any?): String = when (value) {
            null, JSONObject.NULL -> ""
            is String -> value.trim()
            is Number, is Boolean -> value.toString()
            else -> ""
        }
        fun keyName(key: String) = Normalizer.normalize(key.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9_]"), "")
        fun values(obj: JSONObject): Map<String, Any?> {
            val result = linkedMapOf<String, Any?>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val normalized = keyName(key)
                for ((field, names) in aliases) if (normalized in names) {
                    val raw = obj.opt(key)
                    result[field] = if (field == "author" && raw is JSONObject) {
                        raw.optString("username").ifBlank { raw.optString("name") }.ifBlank { raw.optString("full_name") }
                    } else raw
                }
            }
            return result
        }
        fun strings(value: Any?): List<String> = when (value) {
            is JSONArray -> (0 until value.length()).mapNotNull { text(value.opt(it)).takeIf(String::isNotBlank) }
            is String -> value.split(Regex("[,;]")).map(String::trim).filter(String::isNotBlank)
            else -> emptyList()
        }
        fun walk(value: Any?, inherited: Map<String, Any?> = emptyMap()) {
            if (cancelled()) throw CancellationException("Import annulé")
            when (value) {
                is JSONObject -> {
                    val local = inherited + values(value)
                    val candidates = mutableListOf<Pair<String, String>>()
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        if (cancelled()) throw CancellationException("Import annulé")
                        val key = keys.next()
                        val raw = text(value.opt(key))
                        if (raw.isBlank()) continue
                        val k = keyName(key)
                        if (k in aliases.getValue("url")) {
                            val match = urlPattern.find(raw)
                            if (match != null) candidates += match.groupValues[1].lowercase(Locale.ROOT) to match.groupValues[2]
                            else if (raw.contains("instagram.com", true)) invalid++
                        }
                        if (k in aliases.getValue("shortcode") && shortcodePattern.matches(raw)) {
                            candidates += "reel" to raw
                        }
                        if (urlPattern.containsMatchIn(raw) && k !in aliases.getValue("url")) {
                            val match = urlPattern.find(raw)!!
                            candidates += match.groupValues[1].lowercase(Locale.ROOT) to match.groupValues[2]
                        }
                    }
                    candidates.distinctBy { it.second.lowercase(Locale.ROOT) }.forEach { (type, code) ->
                        val canonicalType = when (type) { "reels" -> "reel"; else -> type }
                        val key = code.lowercase(Locale.ROOT)
                        val cats = strings(local["category"]).ifEmpty { listOf(defaultCategory) }.distinct()
                        val item = InstagramLibraryItem(
                            shortcode = code,
                            permalink = "https://www.instagram.com/$canonicalType/$code/",
                            mediaType = canonicalType,
                            title = text(local["title"]),
                            caption = text(local["caption"]),
                            author = text(local["author"]).removePrefix("@"),
                            createdAt = text(local["date"]),
                            tags = strings(local["tags"]),
                            thumbnail = text(local["thumbnail"]),
                            categories = cats
                        )
                        val previous = found[key]
                        if (previous != null) duplicates++
                        found[key] = if (previous == null) item else previous.copy(
                            title = previous.title.ifBlank { item.title },
                            caption = previous.caption.ifBlank { item.caption },
                            author = previous.author.ifBlank { item.author },
                            createdAt = previous.createdAt.ifBlank { item.createdAt },
                            tags = (previous.tags + item.tags).distinct(),
                            thumbnail = previous.thumbnail.ifBlank { item.thumbnail },
                            categories = (previous.categories + item.categories).distinct()
                        )
                    }
                    val iterator = value.keys()
                    while (iterator.hasNext()) walk(value.opt(iterator.next()), local)
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i), inherited)
                is String -> {
                    val match = urlPattern.find(value)
                    if (match != null) {
                        val type = match.groupValues[1].lowercase(Locale.ROOT).let { if (it == "reels") "reel" else it }
                        val code = match.groupValues[2]
                        found.putIfAbsent(code.lowercase(Locale.ROOT), InstagramLibraryItem(
                            shortcode = code,
                            permalink = "https://www.instagram.com/$type/$code/",
                            mediaType = type,
                            categories = listOf(defaultCategory)
                        ))
                    }
                }
            }
        }
        walk(root)
        val items = found.values.toList()
        return InstagramImportPreview(
            entries = items,
            duplicateCount = duplicates,
            invalidCount = invalid,
            detectedCategories = items.flatMap { it.categories }.distinct().sorted()
        )
    }

    fun normalizeForSearch(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
}
