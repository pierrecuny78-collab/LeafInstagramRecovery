package com.leafvibe.leafinstagramrecovery

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray

class InstagramLibraryDb(context: Context) : SQLiteOpenHelper(context, "instagram_library.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE entries (
            shortcode TEXT PRIMARY KEY, permalink TEXT NOT NULL, media_type TEXT NOT NULL,
            title TEXT NOT NULL, caption TEXT NOT NULL, author TEXT NOT NULL, created_at TEXT NOT NULL,
            tags TEXT NOT NULL, thumbnail TEXT NOT NULL, categories TEXT NOT NULL,
            notes TEXT NOT NULL, favorite INTEGER NOT NULL DEFAULT 0, watched INTEGER NOT NULL DEFAULT 0
        )""")
        db.execSQL("CREATE INDEX idx_entries_author ON entries(author)")
        db.execSQL("CREATE INDEX idx_entries_favorite ON entries(favorite)")
        db.execSQL("""CREATE TABLE categories (name TEXT PRIMARY KEY COLLATE NOCASE)""")
        listOf("À classer","Humour","Musique","Sport","Voyage","Cuisine","Animaux","Tutoriels","Inspiration","Mode","Technologie","Autres")
            .forEach { insertCategory(db, it) }
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

    @Synchronized fun all(): List<InstagramLibraryItem> {
        val result = mutableListOf<InstagramLibraryItem>()
        readableDatabase.rawQuery("SELECT * FROM entries ORDER BY rowid DESC", null).use { c ->
            while (c.moveToNext()) result += InstagramLibraryItem(
                shortcode=c.getString(0), permalink=c.getString(1), mediaType=c.getString(2),
                title=c.getString(3), caption=c.getString(4), author=c.getString(5), createdAt=c.getString(6),
                tags=decode(c.getString(7)), thumbnail=c.getString(8), categories=decode(c.getString(9)),
                notes=c.getString(10), favorite=c.getInt(11)==1, watched=c.getInt(12)==1
            )
        }
        return result
    }

    @Synchronized fun categories(): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT name FROM categories ORDER BY name COLLATE NOCASE", null).use { c -> while(c.moveToNext()) result += c.getString(0) }
        return result
    }

    @Synchronized fun upsert(items: List<InstagramLibraryItem>, replace: Boolean = false): Int {
        val db = writableDatabase
        db.beginTransaction()
        var inserted = 0
        try {
            if (replace) db.delete("entries", null, null)
            items.forEach { item ->
                var finalTags=item.tags
                var finalCategories=item.categories
                var finalNotes=item.notes
                var finalFavorite=item.favorite
                var finalWatched=item.watched
                val existing = db.query("entries", arrayOf("tags","categories","notes","favorite","watched"), "shortcode=?", arrayOf(item.shortcode), null,null,null).use { cursor ->
                    if(cursor.moveToFirst()) {
                        finalTags=(decode(cursor.getString(0))+item.tags).distinct()
                        finalCategories=(decode(cursor.getString(1))+item.categories).distinct()
                        finalNotes=item.notes.ifBlank { cursor.getString(2) }
                        finalFavorite=item.favorite || cursor.getInt(3)==1
                        finalWatched=item.watched || cursor.getInt(4)==1
                        true
                    } else false
                }
                val values = ContentValues().apply {
                    put("shortcode",item.shortcode); put("permalink",item.permalink); put("media_type",item.mediaType)
                    put("title",item.title); put("caption",item.caption); put("author",item.author); put("created_at",item.createdAt)
                    put("tags",encode(finalTags)); put("thumbnail",item.thumbnail); put("categories",encode(finalCategories))
                    put("notes",finalNotes); put("favorite",if(finalFavorite) 1 else 0); put("watched",if(finalWatched) 1 else 0)
                }
                db.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                if (!existing) inserted++
                finalCategories.forEach { insertCategory(db, it) }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return inserted
    }

    @Synchronized fun update(item: InstagramLibraryItem) = upsert(listOf(item))
    @Synchronized fun createCategory(name: String) { insertCategory(writableDatabase, name.trim()) }
    @Synchronized fun renameCategory(old: String, new: String) {
        val db=writableDatabase; db.beginTransaction()
        try {
            db.update("categories", ContentValues().apply { put("name",new.trim()) }, "name=?", arrayOf(old))
            all().forEach { item -> if(old in item.categories) update(item.copy(categories=(item.categories-old+new.trim()).distinct())) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun deleteCategory(name: String) {
        val db=writableDatabase; db.beginTransaction()
        try {
            db.delete("categories","name=?", arrayOf(name))
            all().filter { name in it.categories }.forEach { item ->
                val remaining=item.categories-name
                update(item.copy(categories=remaining.ifEmpty { listOf("À classer") }))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun exportJson(): String {
        val array=JSONArray()
        all().forEach { item -> array.put(org.json.JSONObject().apply {
            put("shortcode",item.shortcode); put("url",item.permalink); put("media_type",item.mediaType)
            put("title",item.title); put("caption",item.caption); put("author",item.author); put("created_at",item.createdAt)
            put("tags",JSONArray(item.tags)); put("thumbnail",item.thumbnail); put("categories",JSONArray(item.categories))
            put("notes",item.notes); put("favorite",item.favorite); put("watched",item.watched)
        }) }
        return org.json.JSONObject().put("format","LeafInstagramRecovery-library-v1").put("entries",array).toString(2)
    }
    private fun insertCategory(db: SQLiteDatabase, name: String) {
        if(name.isBlank()) return
        db.insertWithOnConflict("categories",null,ContentValues().apply { put("name",name) },SQLiteDatabase.CONFLICT_IGNORE)
    }
    private fun encode(values: List<String>)=JSONArray(values).toString()
    private fun decode(raw: String)=runCatching { val a=JSONArray(raw); (0 until a.length()).map { a.getString(it) } }.getOrDefault(emptyList())
}
