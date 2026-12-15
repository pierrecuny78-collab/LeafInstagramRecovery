package com.leafvibe.leafinstagramrecovery

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.util.Locale

/**
 * Bibliothèque modifiable (playlists/catégories, notes, favoris, vu) et
 * registre des JSON déposés. Les copies originales des JSON vivent dans
 * JsonSourceStore, hors de cette base : renommer ou supprimer une playlist
 * ne modifie jamais un fichier JSON.
 */
class InstagramLibraryDb(context: Context) :
    SQLiteOpenHelper(context, "instagram_library.db", null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE entries (
            shortcode TEXT PRIMARY KEY, permalink TEXT NOT NULL, media_type TEXT NOT NULL,
            title TEXT NOT NULL, caption TEXT NOT NULL, author TEXT NOT NULL, created_at TEXT NOT NULL,
            tags TEXT NOT NULL, thumbnail TEXT NOT NULL, categories TEXT NOT NULL,
            notes TEXT NOT NULL, favorite INTEGER NOT NULL DEFAULT 0, watched INTEGER NOT NULL DEFAULT 0,
            description TEXT NOT NULL DEFAULT '', source_type TEXT NOT NULL DEFAULT 'instagram',
            local_uri TEXT NOT NULL DEFAULT '', search_text TEXT NOT NULL DEFAULT ''
        )"""
        )
        createAuxTables(db)
        DEFAULT_CATEGORIES.forEach { insertCategory(db, it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Migration v1 -> v2 sans perte : nouvelles colonnes + registre JSON.
            db.execSQL("ALTER TABLE entries ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE entries ADD COLUMN source_type TEXT NOT NULL DEFAULT 'instagram'")
            db.execSQL("ALTER TABLE entries ADD COLUMN local_uri TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE entries ADD COLUMN search_text TEXT NOT NULL DEFAULT ''")
            createAuxTables(db)
            db.query("entries", ENTRY_COLUMNS, null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val item = cursor.toItem()
                    db.update(
                        "entries",
                        ContentValues().apply {
                            put("description", item.caption)
                            put("search_text", LibrarySearch.searchText(item.copy(description = item.caption)))
                        },
                        "shortcode=?", arrayOf(item.shortcode)
                    )
                }
            }
        }
    }

    private fun createAuxTables(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_author ON entries(author)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_favorite ON entries(favorite)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_source_type ON entries(source_type)")
        db.execSQL("CREATE TABLE IF NOT EXISTS categories (name TEXT PRIMARY KEY COLLATE NOCASE)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS json_sources (
            id TEXT PRIMARY KEY, display_name TEXT NOT NULL, size_bytes INTEGER NOT NULL,
            sha256 TEXT NOT NULL, imported_at TEXT NOT NULL, entry_count INTEGER NOT NULL DEFAULT 0,
            duplicate_count INTEGER NOT NULL DEFAULT 0, invalid_count INTEGER NOT NULL DEFAULT 0,
            stored_file_name TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'ok'
        )"""
        )
        // Provenance : quelles entrées viennent de quel JSON déposé.
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS entry_sources (
            shortcode TEXT NOT NULL, source_id TEXT NOT NULL,
            PRIMARY KEY (shortcode, source_id)
        )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entry_sources_source ON entry_sources(source_id)")
    }

    // ------------------------------------------------------------------ lecture

    @Synchronized
    fun all(): List<InstagramLibraryItem> = queryItems("SELECT ${ENTRY_COLUMNS.joinToString()} FROM entries ORDER BY rowid DESC")

    @Synchronized
    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM entries", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    @Synchronized
    fun categories(): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT name FROM categories ORDER BY name COLLATE NOCASE", null
        ).use { c -> while (c.moveToNext()) result += c.getString(0) }
        return result
    }

    /** Playlists/catégories avec leur nombre de vidéos. */
    @Synchronized
    fun categoriesWithCounts(): List<Pair<String, Int>> {
        val counts = mutableMapOf<String, Int>()
        readableDatabase.rawQuery("SELECT categories FROM entries", null).use { c ->
            while (c.moveToNext()) decode(c.getString(0)).forEach { name ->
                counts[name] = (counts[name] ?: 0) + 1
            }
        }
        return categories().map { it to (counts[it] ?: 0) }
    }

    /**
     * Recherche dans la bibliothèque uniquement (jamais Instagram en direct).
     * Jetons ET sur le texte normalisé indexé, puis classement par pertinence.
     */
    @Synchronized
    fun search(
        query: String = "",
        category: String? = null,
        favoritesOnly: Boolean = false,
        watched: Boolean? = null,
        sort: String = SORT_RECENT,
        limit: Int = 1000,
        offset: Int = 0
    ): List<InstagramLibraryItem> {
        val (where, args) = filters(query, category, favoritesOnly, watched)
        val order = when (sort) {
            SORT_OLDEST -> "rowid ASC"
            SORT_TITLE -> "title COLLATE NOCASE ASC"
            SORT_AUTHOR -> "author COLLATE NOCASE ASC"
            SORT_FAVORITES -> "favorite DESC, rowid DESC"
            else -> "rowid DESC"
        }
        val sql = "SELECT ${ENTRY_COLUMNS.joinToString()} FROM entries $where ORDER BY $order LIMIT ? OFFSET ?"
        val items = queryItems(sql, args + limit.toString() + offset.toString())
        return if (query.isBlank() || sort != SORT_RECENT) items
        else LibrarySearch.filterAndRank(items, query)
    }

    @Synchronized
    fun searchCount(
        query: String = "",
        category: String? = null,
        favoritesOnly: Boolean = false,
        watched: Boolean? = null
    ): Int {
        val (where, args) = filters(query, category, favoritesOnly, watched)
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM entries $where", args).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    /** Vidéos au hasard, dans toute la bibliothèque ou le filtre courant. */
    @Synchronized
    fun random(
        query: String = "",
        category: String? = null,
        favoritesOnly: Boolean = false,
        watched: Boolean? = null,
        limit: Int = 50
    ): List<InstagramLibraryItem> {
        val (where, args) = filters(query, category, favoritesOnly, watched)
        return queryItems(
            "SELECT ${ENTRY_COLUMNS.joinToString()} FROM entries $where ORDER BY RANDOM() LIMIT ?",
            args + limit.toString()
        )
    }

    /** Suggestions immédiates pour la barre de recherche. */
    @Synchronized
    fun suggestions(query: String, limit: Int = 8): List<String> {
        val q = InstagramJsonParser.normalizeForSearch(query)
        val pool = LinkedHashSet<String>()
        pool += categories()
        readableDatabase.rawQuery(
            "SELECT DISTINCT author FROM entries WHERE author <> '' LIMIT 500", null
        ).use { c -> while (c.moveToNext()) pool += "@" + c.getString(0) }
        readableDatabase.rawQuery(
            "SELECT tags, title FROM entries ORDER BY rowid DESC LIMIT 500", null
        ).use { c ->
            while (c.moveToNext()) {
                decode(c.getString(0)).forEach { pool += "#$it" }
                c.getString(1).takeIf { it.isNotBlank() }?.let { pool += it }
            }
        }
        if (q.isBlank()) return pool.take(limit)
        return pool.filter {
            val normalized = InstagramJsonParser.normalizeForSearch(it.removePrefix("@").removePrefix("#"))
            normalized.startsWith(q) || normalized.contains(" $q")
        }.take(limit)
    }

    private fun filters(
        query: String,
        category: String?,
        favoritesOnly: Boolean,
        watched: Boolean?
    ): Pair<String, Array<String>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        LibrarySearch.tokens(query).forEach { token ->
            clauses += "search_text LIKE ?"
            args += "%$token%"
        }
        if (!category.isNullOrBlank() && category != ALL_CATEGORIES) {
            clauses += "categories LIKE ?"
            args += "%\"${category.replace("\"", "")}\"%"
        }
        if (favoritesOnly) clauses += "favorite = 1"
        if (watched != null) clauses += if (watched) "watched = 1" else "watched = 0"
        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        return where to args.toTypedArray()
    }

    // ------------------------------------------------------------------ écriture bibliothèque

    /**
     * Fusion sans perte. Avec [replace], les entrées sont remplacées mais les
     * playlists/catégories créées par Pierre et le registre JSON sont conservés.
     * Retourne le nombre de nouvelles entrées.
     */
    @Synchronized
    fun upsert(items: List<InstagramLibraryItem>, replace: Boolean = false): Int {
        val db = writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            if (replace) {
                db.delete("entries", null, null)
                db.delete("entry_sources", null, null)
            }
            items.forEach { item ->
                val existing = db.query(
                    "entries", ENTRY_COLUMNS, "shortcode=?",
                    arrayOf(item.shortcode), null, null, null
                ).use { cursor -> if (cursor.moveToFirst()) cursor.toItem() else null }
                val merged = if (existing == null) item else LibraryMerge.merge(existing, item)
                db.insertWithOnConflict(
                    "entries", null, merged.toValues(), SQLiteDatabase.CONFLICT_REPLACE
                )
                if (existing == null) inserted++
                merged.categories.forEach { insertCategory(db, it) }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    @Synchronized
    fun update(item: InstagramLibraryItem) {
        upsert(listOf(item))
    }

    @Synchronized
    fun deleteEntry(shortcode: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entries", "shortcode=?", arrayOf(shortcode))
            db.delete("entry_sources", "shortcode=?", arrayOf(shortcode))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ------------------------------------------------------------------ playlists / catégories
    // Ces opérations ne touchent que la bibliothèque modifiable, jamais les JSON originaux.

    @Synchronized
    fun createCategory(name: String) {
        insertCategory(writableDatabase, name.trim())
    }

    @Synchronized
    fun renameCategory(old: String, new: String) {
        val target = new.trim()
        if (target.isBlank() || old.equals(target, ignoreCase = true)) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertCategory(db, target)
            rewriteCategories(db) { cats ->
                if (cats.any { it.equals(old, ignoreCase = true) })
                    (cats.filterNot { it.equals(old, ignoreCase = true) } + target)
                        .distinctBy { it.lowercase(Locale.ROOT) }
                else cats
            }
            db.delete("categories", "name=?", arrayOf(old))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteCategory(name: String) {
        if (name == DEFAULT_CATEGORY) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertCategory(db, DEFAULT_CATEGORY)
            rewriteCategories(db) { cats ->
                val remaining = cats.filterNot { it.equals(name, ignoreCase = true) }
                if (remaining.size == cats.size) cats else remaining.ifEmpty { listOf(DEFAULT_CATEGORY) }
            }
            db.delete("categories", "name=?", arrayOf(name))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Réécrit les catégories des entrées dans la transaction déjà ouverte. */
    private fun rewriteCategories(db: SQLiteDatabase, transform: (List<String>) -> List<String>) {
        val updates = mutableListOf<Pair<String, List<String>>>()
        db.query("entries", arrayOf("shortcode", "categories"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val before = decode(c.getString(1))
                val after = transform(before)
                if (after != before) updates += c.getString(0) to after
            }
        }
        updates.forEach { (shortcode, cats) ->
            db.update(
                "entries",
                ContentValues().apply { put("categories", encode(cats)) },
                "shortcode=?", arrayOf(shortcode)
            )
        }
        // Le texte de recherche contient les catégories : le rafraîchir.
        if (updates.isNotEmpty()) {
            db.query("entries", ENTRY_COLUMNS, null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val item = c.toItem()
                    db.update(
                        "entries",
                        ContentValues().apply { put("search_text", LibrarySearch.searchText(item)) },
                        "shortcode=?", arrayOf(item.shortcode)
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------ registre JSON

    @Synchronized
    fun jsonSources(): List<JsonSourceRecord> {
        val result = mutableListOf<JsonSourceRecord>()
        readableDatabase.rawQuery(
            "SELECT id, display_name, size_bytes, sha256, imported_at, entry_count, " +
                "duplicate_count, invalid_count, stored_file_name, status " +
                "FROM json_sources ORDER BY imported_at DESC", null
        ).use { c ->
            while (c.moveToNext()) result += JsonSourceRecord(
                id = c.getString(0), displayName = c.getString(1), sizeBytes = c.getLong(2),
                sha256 = c.getString(3), importedAt = c.getString(4), entryCount = c.getInt(5),
                duplicateCount = c.getInt(6), invalidCount = c.getInt(7),
                storedFileName = c.getString(8), status = c.getString(9)
            )
        }
        return result
    }

    @Synchronized
    fun registerJsonSource(record: JsonSourceRecord) {
        writableDatabase.insertWithOnConflict(
            "json_sources", null, ContentValues().apply {
                put("id", record.id); put("display_name", record.displayName)
                put("size_bytes", record.sizeBytes); put("sha256", record.sha256)
                put("imported_at", record.importedAt); put("entry_count", record.entryCount)
                put("duplicate_count", record.duplicateCount); put("invalid_count", record.invalidCount)
                put("stored_file_name", record.storedFileName); put("status", record.status)
            }, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    @Synchronized
    fun updateJsonSourceStatus(id: String, status: String) {
        writableDatabase.update(
            "json_sources", ContentValues().apply { put("status", status) },
            "id=?", arrayOf(id)
        )
    }

    /** Relie des entrées au JSON dont elles proviennent. */
    @Synchronized
    fun linkEntriesToSource(shortcodes: List<String>, sourceId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            shortcodes.forEach { code ->
                db.insertWithOnConflict(
                    "entry_sources", null, ContentValues().apply {
                        put("shortcode", code); put("source_id", sourceId)
                    }, SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Retire de la bibliothèque les entrées qui ne proviennent que de ce JSON.
     * La copie originale enregistrée n'est pas touchée.
     * Retourne le nombre d'entrées retirées.
     */
    @Synchronized
    fun removeEntriesFromSource(sourceId: String): Int {
        val db = writableDatabase
        var removed = 0
        db.beginTransaction()
        try {
            val onlyFromThis = mutableListOf<String>()
            db.rawQuery(
                "SELECT shortcode FROM entry_sources WHERE source_id=? AND shortcode NOT IN " +
                    "(SELECT shortcode FROM entry_sources WHERE source_id<>?)",
                arrayOf(sourceId, sourceId)
            ).use { c -> while (c.moveToNext()) onlyFromThis += c.getString(0) }
            onlyFromThis.forEach { code ->
                removed += db.delete("entries", "shortcode=?", arrayOf(code))
            }
            db.delete("entry_sources", "source_id=?", arrayOf(sourceId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return removed
    }

    /** Retire le JSON du registre (la copie stockée est supprimée par JsonSourceStore). */
    @Synchronized
    fun unregisterJsonSource(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entry_sources", "source_id=?", arrayOf(id))
            db.delete("json_sources", "id=?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun exportJson(): String = LibraryExport.toJson(all())

    // ------------------------------------------------------------------ interne

    private fun queryItems(sql: String, args: Array<String> = emptyArray()): List<InstagramLibraryItem> {
        val result = mutableListOf<InstagramLibraryItem>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) result += c.toItem()
        }
        return result
    }

    private fun Cursor.toItem(): InstagramLibraryItem {
        fun col(name: String): Int = getColumnIndex(name)
        fun str(name: String): String = col(name).takeIf { it >= 0 }?.let { getString(it) } ?: ""
        fun int(name: String): Int = col(name).takeIf { it >= 0 }?.let { getInt(it) } ?: 0
        return InstagramLibraryItem(
            shortcode = str("shortcode"), permalink = str("permalink"), mediaType = str("media_type"),
            title = str("title"), caption = str("caption"), author = str("author"),
            createdAt = str("created_at"), tags = decode(str("tags")), thumbnail = str("thumbnail"),
            categories = decode(str("categories")), notes = str("notes"),
            favorite = int("favorite") == 1, watched = int("watched") == 1,
            description = str("description"),
            sourceType = str("source_type").ifBlank { LibrarySourceType.INSTAGRAM },
            localUri = str("local_uri")
        )
    }

    private fun InstagramLibraryItem.toValues(): ContentValues = ContentValues().apply {
        put("shortcode", shortcode); put("permalink", permalink); put("media_type", mediaType)
        put("title", title); put("caption", caption); put("author", author); put("created_at", createdAt)
        put("tags", encode(tags)); put("thumbnail", thumbnail); put("categories", encode(categories))
        put("notes", notes); put("favorite", if (favorite) 1 else 0); put("watched", if (watched) 1 else 0)
        put("description", description); put("source_type", sourceType); put("local_uri", localUri)
        put("search_text", LibrarySearch.searchText(this@toValues))
    }

    private fun insertCategory(db: SQLiteDatabase, name: String) {
        if (name.isBlank()) return
        db.insertWithOnConflict(
            "categories", null,
            ContentValues().apply { put("name", name.trim()) },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    private fun encode(values: List<String>): String = JSONArray(values).toString()

    private fun decode(raw: String?): List<String> = runCatching {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())

    companion object {
        private const val DATABASE_VERSION = 2
        const val DEFAULT_CATEGORY = "À classer"
        const val ALL_CATEGORIES = "Toutes"
        const val SORT_RECENT = "Récents"
        const val SORT_OLDEST = "Anciens"
        const val SORT_TITLE = "Titre"
        const val SORT_AUTHOR = "Auteur"
        const val SORT_FAVORITES = "Favoris"
        private val ENTRY_COLUMNS = arrayOf(
            "shortcode", "permalink", "media_type", "title", "caption", "author", "created_at",
            "tags", "thumbnail", "categories", "notes", "favorite", "watched",
            "description", "source_type", "local_uri"
        )
        private val DEFAULT_CATEGORIES = listOf(
            DEFAULT_CATEGORY, "Humour", "Musique", "Sport", "Voyage", "Cuisine", "Animaux",
            "Tutoriels", "Inspiration", "Mode", "Technologie", "Autres"
        )
    }
}
