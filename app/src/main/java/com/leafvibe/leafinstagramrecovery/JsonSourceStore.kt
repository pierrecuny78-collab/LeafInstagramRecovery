package com.leafvibe.leafinstagramrecovery

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Registre d'un fichier JSON déposé par Pierre.
 *
 * Le fichier original choisi dans le sélecteur Android n'est jamais modifié.
 * Une copie exacte est conservée dans le stockage privé de l'APK, nommée par
 * son empreinte SHA-256 et rendue non modifiable. Modifier, renommer ou
 * supprimer une playlist/catégorie dans la bibliothèque ne touche jamais
 * cette copie : seules les actions explicites de la page Paramètres
 * (« supprimer la copie enregistrée ») peuvent l'effacer de l'APK.
 */
data class JsonSourceRecord(
    val id: String,
    val displayName: String,
    val sizeBytes: Long,
    val sha256: String,
    val importedAt: String,
    val entryCount: Int = 0,
    val duplicateCount: Int = 0,
    val invalidCount: Int = 0,
    val storedFileName: String = "",
    val status: String = STATUS_OK
) {
    companion object {
        const val STATUS_OK = "ok"
        const val STATUS_MISSING = "missing"
        const val STATUS_CORRUPT = "corrupt"
    }
}

class JsonSourceStore(private val directory: File) {

    init {
        directory.mkdirs()
    }

    fun fileFor(record: JsonSourceRecord): File = File(directory, record.storedFileName)

    /**
     * Copie le flux dans le stockage privé en calculant l'empreinte.
     * Si un fichier identique (même empreinte) existe déjà, il est réutilisé
     * tel quel : aucun écrasement, l'original reste intact.
     * Retourne (nom du fichier stocké, empreinte, taille, déjà présent).
     */
    fun storeOriginal(input: InputStream, maxBytes: Long = MAX_JSON_BYTES): StoredOriginal {
        val temp = File.createTempFile("import-", ".tmp", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            input.use { stream ->
                temp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= maxBytes) {
                            "Fichier supérieur à ${maxBytes / (1024 * 1024)} Mo."
                        }
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val target = File(directory, "$sha256.json")
            val alreadyPresent = target.exists()
            if (alreadyPresent) {
                temp.delete()
            } else {
                check(temp.renameTo(target)) { "Impossible d'enregistrer la copie du JSON." }
                // Copie immuable : lecture seule pour l'application elle-même.
                target.setReadOnly()
            }
            return StoredOriginal(target.name, sha256, total, alreadyPresent)
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    fun readOriginal(record: JsonSourceRecord): String {
        val file = fileFor(record)
        check(file.exists()) { "La copie enregistrée de « ${record.displayName} » est introuvable." }
        return file.readText(Charsets.UTF_8)
    }

    /** Vérifie que la copie enregistrée est toujours identique à l'original déposé. */
    fun verifyIntegrity(record: JsonSourceRecord): String {
        val file = fileFor(record)
        if (!file.exists()) return JsonSourceRecord.STATUS_MISSING
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return if (actual == record.sha256) JsonSourceRecord.STATUS_OK
        else JsonSourceRecord.STATUS_CORRUPT
    }

    /**
     * Supprime uniquement la copie conservée dans l'APK.
     * Le fichier externe d'origine, choisi par Pierre, n'est jamais touché.
     */
    fun deleteStoredCopy(record: JsonSourceRecord): Boolean {
        val file = fileFor(record)
        if (!file.exists()) return true
        file.setWritable(true)
        return file.delete()
    }

    data class StoredOriginal(
        val storedFileName: String,
        val sha256: String,
        val sizeBytes: Long,
        val alreadyPresent: Boolean
    )

    companion object {
        const val MAX_JSON_BYTES: Long = 256L * 1024 * 1024
    }
}
