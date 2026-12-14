package com.leafvibe.leafinstagramrecovery

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le JSON original déposé doit rester intact : copie immuable nommée par
 * empreinte, vérification d'intégrité, réutilisation sans écrasement.
 */
class JsonSourceStoreTest {

    private fun tempStore(): Pair<JsonSourceStore, File> {
        val dir = Files.createTempDirectory("json-originals").toFile()
        return JsonSourceStore(dir) to dir
    }

    @Test fun storedOriginalIsExactCopyWithHash() {
        val (store, dir) = tempStore()
        val content = """[{"url":"https://www.instagram.com/reel/ABCdef12345/"}]"""
        val stored = store.storeOriginal(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)))
        assertFalse(stored.alreadyPresent)
        assertEquals(content.toByteArray(Charsets.UTF_8).size.toLong(), stored.sizeBytes)
        assertEquals(64, stored.sha256.length)
        val record = JsonSourceRecord(
            id = "1", displayName = "instagram-2025.json", sizeBytes = stored.sizeBytes,
            sha256 = stored.sha256, importedAt = "2026-12-14T22:50:00Z",
            storedFileName = stored.storedFileName
        )
        assertEquals(content, store.readOriginal(record))
        assertEquals(JsonSourceRecord.STATUS_OK, store.verifyIntegrity(record))
        val permissions = Files.getPosixFilePermissions(File(dir, stored.storedFileName).toPath())
        assertFalse(permissions.contains(java.nio.file.attribute.PosixFilePermission.OWNER_WRITE))
    }

    @Test fun redepositingSameFileReusesOriginalWithoutOverwriting() {
        val (store, _) = tempStore()
        val content = """{"a":1}"""
        val first = store.storeOriginal(ByteArrayInputStream(content.toByteArray()))
        val second = store.storeOriginal(ByteArrayInputStream(content.toByteArray()))
        assertTrue(second.alreadyPresent)
        assertEquals(first.storedFileName, second.storedFileName)
        assertEquals(first.sha256, second.sha256)
    }

    @Test fun differentFilesGetDifferentImmutableCopies() {
        val (store, dir) = tempStore()
        val a = store.storeOriginal(ByteArrayInputStream("""{"a":1}""".toByteArray()))
        val b = store.storeOriginal(ByteArrayInputStream("""{"b":2}""".toByteArray()))
        assertTrue(a.storedFileName != b.storedFileName)
        assertEquals(2, dir.listFiles()?.size)
    }

    @Test fun integrityCheckDetectsTamperingAndMissingCopy() {
        val (store, dir) = tempStore()
        val stored = store.storeOriginal(ByteArrayInputStream("""{"a":1}""".toByteArray()))
        val record = JsonSourceRecord(
            id = "1", displayName = "x.json", sizeBytes = stored.sizeBytes,
            sha256 = stored.sha256, importedAt = "2026-12-14T22:50:00Z",
            storedFileName = stored.storedFileName
        )
        val file = File(dir, stored.storedFileName)
        file.setWritable(true)
        file.writeText("""{"a":999}""")
        assertEquals(JsonSourceRecord.STATUS_CORRUPT, store.verifyIntegrity(record))
        assertTrue(store.deleteStoredCopy(record))
        assertEquals(JsonSourceRecord.STATUS_MISSING, store.verifyIntegrity(record))
    }

    @Test(expected = IllegalArgumentException::class)
    fun oversizedFileIsRejectedWithoutPartialCopy() {
        val (store, dir) = tempStore()
        try {
            store.storeOriginal(ByteArrayInputStream(ByteArray(2048)), maxBytes = 1024)
        } finally {
            assertTrue(dir.listFiles().isNullOrEmpty())
        }
    }
}
