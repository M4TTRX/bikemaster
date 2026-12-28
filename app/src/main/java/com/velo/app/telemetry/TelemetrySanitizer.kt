package com.velo.app.telemetry

/**
 * Pure sanitizer applied to every telemetry message and attribute map before any log
 * can leave the device, ensuring EU/GDPR data minimization and preventing leakage of
 * personal, location, health, or device-identifying values.
 */
object TelemetrySanitizer {

    private val MAC_ADDRESS_REGEX = Regex("""\b(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b""")
    private val URI_REGEX = Regex("""(?:content|file|https?)://[^\s,;'"\])}]+""", RegexOption.IGNORE_CASE)
    private val FILE_PATH_REGEX = Regex("""/(?:data|storage|sdcard|mnt|proc|system)/[^\s,;'"\])}]+""")
    private val COORDINATE_PAIR_REGEX = Regex("""-?\d{1,3}\.\d{3,}\s*,\s*-?\d{1,3}\.\d{3,}""")
    private val HEART_RATE_REGEX = Regex("""\b\d{1,3}\s*bpm\b""", RegexOption.IGNORE_CASE)

    private val FORBIDDEN_ATTRIBUTE_KEYS = setOf(
        "lat",
        "lon",
        "latitude",
        "longitude",
        "mac",
        "address",
        "device_name",
        "sensor_name",
        "bpm",
        "heart_rate",
        "title",
        "route_name",
        "user",
        "email",
        "ip",
        "uri",
        "path"
    )

    fun sanitizeMessage(raw: String): String {
        return raw
            .replace(URI_REGEX, "[REDACTED_URI]")
            .replace(FILE_PATH_REGEX, "[REDACTED_PATH]")
            .replace(MAC_ADDRESS_REGEX, "[REDACTED_MAC]")
            .replace(COORDINATE_PAIR_REGEX, "[REDACTED_COORD]")
            .replace(HEART_RATE_REGEX, "[REDACTED_HR]")
    }

    fun sanitizeAttributes(attributes: Map<String, Any?>): Map<String, Any> {
        if (attributes.isEmpty()) return emptyMap()
        val sanitized = LinkedHashMap<String, Any>(attributes.size)
        for ((key, value) in attributes) {
            val normalizedKey = key.lowercase()
            if (value != null && normalizedKey !in FORBIDDEN_ATTRIBUTE_KEYS) {
                sanitized[key] = when (value) {
                    is String -> sanitizeMessage(value)
                    is Number, is Boolean -> value
                    is Collection<*> -> value.filterNotNull().map { item ->
                        if (item is String) sanitizeMessage(item) else item
                    }
                    else -> sanitizeMessage(value.toString())
                }
            }
        }
        return sanitized
    }
}
