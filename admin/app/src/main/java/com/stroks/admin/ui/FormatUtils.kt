package com.stroks.admin.ui

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Formato legible para la UI: fechas ISO de GitHub/manifest y tamaños
 * en MB con un decimal, en vez de fechas crudas y KB/bytes.
 */

/** "2026-12-15T12:36:42Z" -> "15 dic 2026, 06:36" en hora local. */
fun formatIsoDate(iso: String): String {
    if (iso.isBlank()) return "Sin fecha"
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX"
    )
    for (pattern in patterns) {
        try {
            val parser = SimpleDateFormat(pattern, Locale.US)
            if (pattern.endsWith("'Z'")) {
                parser.timeZone = TimeZone.getTimeZone("UTC")
            }
            val date = parser.parse(iso) ?: continue
            val formatter = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "MX"))
            return formatter.format(date)
        } catch (e: Exception) {
            // Probar el siguiente patrón; si ninguno sirve, se devuelve
            // el texto original para no perder la información.
        }
    }
    return iso
}

/** Bytes -> "19.2 MB" con un decimal. */
fun formatSizeMb(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
