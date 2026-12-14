package com.leafvibe.leafinstagramrecovery

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CancellationException

/** Type de source d'une entrée de la bibliothèque. */
object LibrarySourceType {
    const val INSTAGRAM = "instagram"
    const val LOCAL = "local"
}

/**
 * Une entrée de la bibliothèque modifiable (playlists, notes, favoris...).
 * Ce n'est jamais le fichier JSON original : celui-ci est conservé à part,
 * intact, dans le registre des sources (voir JsonSourceStore).
 *
 * [shortcode] sert d'identifiant stable : shortcode Instagram, ou
 * "local:<empreinte>" pour une vidéo locale ajoutée manuellement.
 */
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
    val watched: Boolean = false,
    /** Description affichée sous la vidéo ; à défaut, la légende est utilisée. */
    val description: String = "",
    val sourceType: String = LibrarySourceType.INSTAGRAM,
    /** URI ou chemin privé de la vidéo locale, vide pour Instagram. */
    val localUri: String = ""
) {
    val isLocal: Boolean get() = sourceType == LibrarySourceType.LOCAL
    val displayDescription: String get() = description.ifBlank { caption }
    val displayTitle: String
        get() = title.ifBlank {
            displayDescription.lineSequence().firstOrNull { it.isNotBlank() }?.take(90)
                ?: if (isLocal) "Vidéo locale" else "Publication Instagram"
        }
}

data class InstagramImportPreview(
    val entries: List<InstagramLibraryItem>,
    val duplicateCount: Int,
    val invalidCount: Int,
    val detectedCategories: List<String>
)

object InstagramJsonParser {
    private val urlPattern = Regex(
        """https?://(?:www\.)?instagram\.com/(reel|reels|p|tv)/([A-Za-z0-9_-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val shortcodePattern = Regex("""^[A-Za-z0-9_-]{5,30}$""")
    private val hashtagPattern = Regex("""#([\p{L}\p{N}_]+)""")

    private val aliases = mapOf(
        "title" to setOf("title", "name", "nom", "titre"),
        "caption" to setOf("caption", "legend", "legende", "content", "text"),
        "description" to setOf("description", "desc", "resume", "summary"),
        "author" to setOf("username", "user_name", "author", "owner", "account", "profile", "auteur"),
        "date" to setOf("created_at", "timestamp", "date", "taken_at", "publish_date", "createdat"),
        "category" to setOf("category", "collection", "folder", "album", "group", "categorie", "playlist"),
        "categories" to setOf("categories", "collections", "folders", "albums", "playlists"),
        "tags" to setOf("tags", "hashtags", "labels", "mots_cles", "keywords"),
        "thumbnail" to setOf("thumbnail", "thumbnail_url", "cover", "preview", "image", "display_url", "poster"),
        "url" to setOf("url", "href", "link", "permalink", "media_url", "share_url", "lien"),
        "shortcode" to setOf("shortcode", "code", "media_code"),
        "mediaType" to setOf("media_type", "mediatype", "type"),
        "notes" to setOf("notes", "note", "commentaire", "personal_note"),
        "favorite" to setOf("favorite", "favourite", "favori", "is_favorite"),
        "watched" to setOf("watched", "seen", "vu", "is_watched", "already_seen"),
        "sourceType" to setOf("source_type", "sourcetype"),
        "localUri" to setOf("local_uri", "localuri", "local_path", "file_uri")
    )

    fun parse(
        json: String,
        defaultCategory: String = "À classer",
        cancelled: () -> Boolean = { false }
    ): InstagramImportPreview {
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

        fun keyName(key: String): String = Normalizer.normalize(key.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""[^a-z0-9_]"""), "")

        fun boolValue(value: Any?): Boolean = when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.trim().lowercase(Locale.ROOT) in setOf("true", "1", "oui", "yes")
            else -> false
        }

        fun dateText(value: Any?): String {
            val raw = text(value)
            val asLong = raw.toLongOrNull() ?: return raw
            return runCatching {
                when {
                    asLong in 1_000_000_000L..9_999_999_999L -> Instant.ofEpochSecond(asLong).toString()
                    asLong in 1_000_000_000_000L..9_999_999_999_999L -> Instant.ofEpochMilli(asLong).toString()
                    else -> raw
                }
            }.getOrDefault(raw)
        }

        fun nestedText(value: Any?, vararg keys: String): String = when (value) {
            is JSONObject -> keys.firstNotNullOfOrNull { k ->
                text(value.opt(k)).takeIf { it.isNotBlank() }
            } ?: ""
            else -> text(value)
        }

        fun values(obj: JSONObject): Map<String, Any?> {
            val result = linkedMapOf<String, Any?>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val normalized = keyName(key)
                for ((field, names) in aliases) {
                    if (normalized in names) {
                        val raw = obj.opt(key)
                        result[field] = when (field) {
                            "author" -> nestedText(raw, "username", "name", "full_name", "user_name")
                            "thumbnail" -> nestedText(raw, "url", "src", "href")
                            else -> raw
                        }
                    }
                }
            }
            return result
        }

        fun strings(value: Any?): List<String> = when (value) {
            is JSONArray -> (0 until value.length()).flatMap { strings(value.opt(it)) }
            is JSONObject -> listOfNotNull(
                nestedText(value, "name", "title", "label").takeIf { it.isNotBlank() }
            )
            is String -> value.split(Regex("""[,;]""")).map(String::trim).filter(String::isNotBlank)
            else -> emptyList()
        }

        fun add(item: InstagramLibraryItem) {
            val key = item.shortcode.lowercase(Locale.ROOT)
            val previous = found[key]
            if (previous != null) duplicates++
            found[key] = if (previous == null) item else LibraryMerge.merge(previous, item)
        }

        fun itemFrom(local: Map<String, Any?>, type: String, code: String): InstagramLibraryItem {
            val caption = text(local["caption"])
            val description = text(local["description"])
            val cats = (strings(local["categories"]) + strings(local["category"]))
                .distinctBy { it.lowercase(Locale.ROOT) }
                .ifEmpty { listOf(defaultCategory) }
            val tags = (strings(local["tags"]) +
                hashtagPattern.findAll(caption + " " + description).map { it.groupValues[1] }.toList())
                .map { it.removePrefix("#") }
                .distinctBy { it.lowercase(Locale.ROOT) }
            val sourceType = text(local["sourceType"]).lowercase(Locale.ROOT)
                .takeIf { it == LibrarySourceType.LOCAL } ?: LibrarySourceType.INSTAGRAM
            return InstagramLibraryItem(
                shortcode = code,
                permalink = if (sourceType == LibrarySourceType.LOCAL) ""
                    else "https://www.instagram.com/$type/$code/",
                mediaType = if (sourceType == LibrarySourceType.LOCAL) "local" else type,
                title = text(local["title"]),
                caption = caption,
                author = text(local["author"]).removePrefix("@"),
                createdAt = dateText(local["date"]),
                tags = tags,
                thumbnail = text(local["thumbnail"]),
                categories = cats,
                notes = text(local["notes"]),
                favorite = boolValue(local["favorite"]),
                watched = boolValue(local["watched"]),
                description = description,
                sourceType = sourceType,
                localUri = text(local["localUri"])
            )
        }

        fun declaredType(local: Map<String, Any?>): String =
            when (text(local["mediaType"]).lowercase(Locale.ROOT)) {
                "p", "post", "photo", "image" -> "p"
                "tv", "igtv" -> "tv"
                else -> "reel"
            }

        fun walk(
                value: Any?,
                inherited: Map<String, Any?> = emptyMap(),
                fromArray: Boolean = false,
                bareStringsAreEntries: Boolean = true
            ) {
            if (cancelled()) throw CancellationException("Import annulé")
            when (value) {
                is JSONObject -> {
                    val local = inherited + values(value)
                    val candidates = mutableListOf<Pair<String, String>>()
                    var sawUrlField = false
                    var sawShortcodeField = false
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        if (cancelled()) throw CancellationException("Import annulé")
                        val key = keys.next()
                        val raw = text(value.opt(key))
                        if (raw.isBlank()) continue
                        val k = keyName(key)
                        when {
                            k in aliases.getValue("url") -> {
                                sawUrlField = true
                                val match = urlPattern.find(raw)
                                if (match != null) {
                                    candidates += match.groupValues[1].lowercase(Locale.ROOT) to match.groupValues[2]
                                } else if (text(local["sourceType"]).lowercase(Locale.ROOT) != LibrarySourceType.LOCAL) {
                                    invalid++
                                }
                            }
                            k in aliases.getValue("shortcode") -> {
                                sawShortcodeField = true
                                if (shortcodePattern.matches(raw) || raw.startsWith("local:")) {
                                    candidates += declaredType(local) to raw
                                } else {
                                    invalid++
                                }
                            }
                            urlPattern.containsMatchIn(raw) -> {
                                val match = urlPattern.find(raw)!!
                                candidates += match.groupValues[1].lowercase(Locale.ROOT) to match.groupValues[2]
                            }
                        }
                    }
                    candidates.distinctBy { it.second.lowercase(Locale.ROOT) }.forEach { (type, code) ->
                        val canonicalType = if (type == "reels") "reel" else type
                        add(itemFrom(local, canonicalType, code))
                    }
                    // Héritage limité : catégorie/auteur seulement, pour éviter
                    // qu'un titre de collection devienne le titre de chaque vidéo.
                    val childInherited = linkedMapOf<String, Any?>()
                    inherited["category"]?.let { childInherited["category"] = it }
                    inherited["categories"]?.let { childInherited["categories"] = it }
                    inherited["author"]?.let { childInherited["author"] = it }
                    local["category"]?.let { childInherited["category"] = it }
                    local["categories"]?.let { childInherited["categories"] = it }
                    if (candidates.isEmpty() && !sawUrlField && !sawShortcodeField) {
                        val hasArrayChild = value.keys().asSequence().any { value.opt(it) is JSONArray }
                        val collectionName = text(local["title"])
                        if (hasArrayChild && collectionName.isNotBlank() &&
                            childInherited["category"] == null && childInherited["categories"] == null
                        ) {
                            childInherited["category"] = collectionName
                        }
                    }
                    if (text(local["author"]).isNotBlank()) childInherited["author"] = local["author"]
                    val iterator = value.keys()
                    while (iterator.hasNext()) {
                        val childKey = iterator.next()
                        val child = value.opt(childKey)
                        // Les chaînes de cet objet ont déjà été examinées ci-dessus ;
                        // ne pas les recompter comme des entrées séparées.
                        // Les tableaux de tags/catégories contiennent des mots,
                        // pas des shortcodes : ne pas les prendre pour des vidéos.
                        val metadataArray = keyName(childKey) in
                            (aliases.getValue("tags") + aliases.getValue("categories") +
                                aliases.getValue("category"))
                        if (child is JSONObject || child is JSONArray) {
                            walk(child, childInherited, bareStringsAreEntries = !metadataArray)
                        }
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) walk(
                    value.opt(i), inherited, fromArray = true,
                    bareStringsAreEntries = bareStringsAreEntries
                )
                is String -> {
                    val match = urlPattern.find(value)
                    when {
                        match != null -> {
                            val type = match.groupValues[1].lowercase(Locale.ROOT)
                                .let { if (it == "reels") "reel" else it }
                            add(itemFrom(inherited, type, match.groupValues[2]))
                        }
                        fromArray && bareStringsAreEntries && value.contains("://") -> invalid++
                        fromArray && bareStringsAreEntries && shortcodePattern.matches(value.trim()) ->
                            add(itemFrom(inherited, declaredType(inherited), value.trim()))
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
            detectedCategories = items.flatMap { it.categories }
                .distinctBy { it.lowercase(Locale.ROOT) }.sorted()
        )
    }

    fun normalizeForSearch(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""[^a-z0-9@# ]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}

/**
 * Fusion sans perte entre une entrée existante et une entrée réimportée :
 * les champs vides du nouvel import n'écrasent jamais ce qui est déjà connu,
 * et le classement personnel (catégories, notes, favori, vu) est conservé.
 */
object LibraryMerge {
    fun merge(existing: InstagramLibraryItem, incoming: InstagramLibraryItem): InstagramLibraryItem =
        existing.copy(
            permalink = existing.permalink.ifBlank { incoming.permalink },
            mediaType = if (existing.mediaType == "reel" && incoming.mediaType != "reel")
                incoming.mediaType else existing.mediaType,
            title = existing.title.ifBlank { incoming.title },
            caption = existing.caption.ifBlank { incoming.caption },
            author = existing.author.ifBlank { incoming.author },
            createdAt = existing.createdAt.ifBlank { incoming.createdAt },
            tags = (existing.tags + incoming.tags).distinctBy { it.lowercase(Locale.ROOT) },
            thumbnail = existing.thumbnail.ifBlank { incoming.thumbnail },
            categories = (existing.categories + incoming.categories)
                .distinctBy { it.lowercase(Locale.ROOT) },
            notes = existing.notes.ifBlank { incoming.notes },
            favorite = existing.favorite || incoming.favorite,
            watched = existing.watched || incoming.watched,
            description = existing.description.ifBlank { incoming.description },
            sourceType = if (existing.isLocal || incoming.isLocal)
                LibrarySourceType.LOCAL else LibrarySourceType.INSTAGRAM,
            localUri = existing.localUri.ifBlank { incoming.localUri }
        )
}

/** Recherche avancée locale : jetons ET, préfixes, score par champ, suggestions. */
object LibrarySearch {
    fun tokens(query: String): List<String> =
        InstagramJsonParser.normalizeForSearch(query).split(' ').filter { it.isNotBlank() }

    fun searchText(item: InstagramLibraryItem): String = InstagramJsonParser.normalizeForSearch(
        listOf(
            item.title, item.description, item.caption, item.author,
            item.categories.joinToString(" "), item.tags.joinToString(" "),
            item.notes, item.shortcode
        ).joinToString(" ")
    )

    /** Score > 0 si tous les jetons correspondent (préfixe de mot accepté). */
    fun score(item: InstagramLibraryItem, query: String): Int {
        val queryTokens = tokens(query)
        if (queryTokens.isEmpty()) return 1
        val fields = listOf(
            InstagramJsonParser.normalizeForSearch(item.title) to 8,
            InstagramJsonParser.normalizeForSearch(item.author) to 6,
            InstagramJsonParser.normalizeForSearch(item.categories.joinToString(" ")) to 6,
            InstagramJsonParser.normalizeForSearch(item.tags.joinToString(" ")) to 5,
            InstagramJsonParser.normalizeForSearch(item.description + " " + item.caption) to 3,
            InstagramJsonParser.normalizeForSearch(item.notes + " " + item.shortcode) to 2
        )
        var total = 0
        for (token in queryTokens) {
            var best = 0
            for ((field, weight) in fields) {
                if (field.isBlank()) continue
                val words = field.split(' ')
                best = maxOf(best, when {
                    words.any { it == token } -> weight * 3
                    words.any { it.startsWith(token) } -> weight * 2
                    field.contains(token) -> weight
                    else -> 0
                })
            }
            if (best == 0) return 0
            total += best
        }
        return total
    }

    fun filterAndRank(items: List<InstagramLibraryItem>, query: String): List<InstagramLibraryItem> =
        if (query.isBlank()) items
        else items.map { it to score(it, query) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }

    /** Suggestions immédiates : catégories, auteurs, tags et titres. */
    fun suggestions(
        items: List<InstagramLibraryItem>,
        categories: List<String>,
        query: String,
        limit: Int = 8
    ): List<String> {
        val q = InstagramJsonParser.normalizeForSearch(query)
        if (q.isBlank()) return categories.take(limit)
        val pool = LinkedHashSet<String>()
        pool += categories
        items.forEach { item ->
            if (item.author.isNotBlank()) pool += "@" + item.author
            pool += item.tags.map { "#$it" }
            if (item.title.isNotBlank()) pool += item.title
        }
        return pool.filter {
            val normalized = InstagramJsonParser.normalizeForSearch(it.removePrefix("@").removePrefix("#"))
            normalized.startsWith(q) || normalized.contains(" $q")
        }.take(limit)
    }
}

/** Export JSON de la bibliothèque modifiable, réimportable sans perte. */
object LibraryExport {
    fun toJson(items: List<InstagramLibraryItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("shortcode", item.shortcode)
                put("url", item.permalink)
                put("media_type", item.mediaType)
                put("source_type", item.sourceType)
                put("local_uri", item.localUri)
                put("title", item.title)
                put("caption", item.caption)
                put("description", item.description)
                put("author", item.author)
                put("created_at", item.createdAt)
                put("tags", JSONArray(item.tags))
                put("thumbnail", item.thumbnail)
                put("categories", JSONArray(item.categories))
                put("notes", item.notes)
                put("favorite", item.favorite)
                put("watched", item.watched)
            })
        }
        return JSONObject()
            .put("format", "LeafInstagramRecovery-library-v2")
            .put("entries", array)
            .toString(2)
    }
}
