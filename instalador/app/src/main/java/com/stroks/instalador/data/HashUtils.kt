package com.stroks.instalador.data

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object HashUtils {

    /** SHA-256 en minúsculas hex de un archivo, leyendo por bloques. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(8192)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /** Comparación insensible a mayúsculas y a espacios. */
    fun matches(expectedSha256: String?, actualSha256: String): Boolean {
        if (expectedSha256.isNullOrBlank()) return true
        return expectedSha256.trim().equals(actualSha256.trim(), ignoreCase = true)
    }
}
