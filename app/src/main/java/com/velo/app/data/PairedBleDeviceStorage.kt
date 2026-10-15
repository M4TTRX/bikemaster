package com.velo.app.data

import android.util.Log
import androidx.annotation.Keep
import com.velo.app.model.SensorDataType
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Keep
@Serializable
data class PairedBleDevice(
    val address: String,
    val name: String,
    val detectedCapabilities: Set<SensorDataType> = emptySet(),
    val enabledDataTypes: Set<SensorDataType> = emptySet()
)

object PairedBleDeviceStorage {
    private const val TAG = "PairedBleDeviceStorage"
    const val MAX_NAME_LENGTH = 32
    val MAC_ADDRESS_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /**
     * Validates whether [address] matches the standard Bluetooth MAC address format:
     * XX:XX:XX:XX:XX:XX (where X is a hexadecimal character 0-9, A-F, case-insensitive).
     */
    fun isValidMacAddress(address: String?): Boolean {
        if (address == null) return false
        return MAC_ADDRESS_REGEX.matches(address.trim())
    }

    /**
     * Sanitizes a device name:
     * - Strips non-printable and control characters (ISO control, formatting, etc.)
     * - Trims leading/trailing whitespace
     * - Falls back to a default name if empty
     * - Truncates to a maximum of [MAX_NAME_LENGTH] (32) characters
     */
    fun sanitizeName(name: String?, fallbackAddress: String = ""): String {
        val raw = name ?: ""
        val stripped = raw.filter { ch ->
            !ch.isISOControl() && ch.category != CharCategory.FORMAT && ch.category != CharCategory.CONTROL
        }.trim()

        val clean = if (stripped.isEmpty()) {
            val addr = fallbackAddress.trim()
            if (isValidMacAddress(addr)) {
                "BLE Sensor (${addr.takeLast(5)})"
            } else {
                "Unknown Sensor"
            }
        } else {
            stripped
        }

        return clean.take(MAX_NAME_LENGTH)
    }

    /**
     * Validates and sanitizes a [PairedBleDevice] before persistence:
     * - Throws [IllegalArgumentException] if MAC address is invalid
     * - Normalizes MAC address to uppercase
     * - Sanitizes name (strips control characters, truncates to 32 chars)
     */
    fun sanitizeDevice(device: PairedBleDevice): PairedBleDevice {
        val trimmedAddress = device.address.trim()
        require(isValidMacAddress(trimmedAddress)) {
            "Invalid Bluetooth MAC address: '${device.address}'"
        }
        val sanitizedName = sanitizeName(device.name, trimmedAddress)
        return device.copy(
            address = trimmedAddress.uppercase(),
            name = sanitizedName
        )
    }

    /**
     * Serializes a [PairedBleDevice] into a structured JSON string.
     */
    fun serialize(device: PairedBleDevice): String {
        val sanitized = sanitizeDevice(device)
        return json.encodeToString(sanitized)
    }

    /**
     * Deserializes a string into a [PairedBleDevice].
     * Supports:
     * 1. Structured JSON format
     * 2. Legacy 4-part pipe format: address|name|detectedCaps|enabledCaps
     * 3. Legacy 3-part pipe format: type|address|name
     * Returns null if parsing fails or MAC address is invalid.
     */
    fun deserialize(encoded: String?): PairedBleDevice? {
        if (encoded.isNullOrBlank()) return null
        val trimmed = encoded.trim()

        if (trimmed.startsWith("{")) {
            try {
                val parsed = json.decodeFromString<PairedBleDevice>(trimmed)
                if (isValidMacAddress(parsed.address)) {
                    val addr = parsed.address.trim().uppercase()
                    return parsed.copy(
                        address = addr,
                        name = sanitizeName(parsed.name, addr)
                    )
                }
                return null
            } catch (e: SerializationException) {
                Log.w(TAG, "Failed to parse paired device JSON, falling back to legacy format: ${e.message}")
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid argument decoding paired device JSON, falling back to legacy format: ${e.message}")
            }
        }

        return deserializeLegacy(trimmed)
    }

    /**
     * Deserializes legacy pipe-delimited records:
     * 4-part: address|name|detectedCaps|enabledCaps
     * 3-part: type|address|name
     */
    fun deserializeLegacy(encoded: String): PairedBleDevice? {
        return try {
            val parts = encoded.split("|")
            if (parts.size >= 4) {
                val address = parts[0].trim()
                if (!isValidMacAddress(address)) return null
                val name = parts[1].trim()
                val detected = parseCapabilities(parts[2])
                val enabled = parseCapabilities(parts[3])
                PairedBleDevice(
                    address = address.uppercase(),
                    name = sanitizeName(name, address),
                    detectedCapabilities = detected,
                    enabledDataTypes = enabled
                )
            } else if (parts.size == 3) {
                val oldType = parts[0].trim()
                val address = parts[1].trim()
                if (!isValidMacAddress(address)) return null
                val name = parts[2].trim()
                val caps = when (oldType) {
                    "HEART_RATE" -> setOf(SensorDataType.HEART_RATE)
                    "CADENCE_SPEED" -> setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
                    "POWER" -> setOf(SensorDataType.POWER, SensorDataType.CADENCE)
                    else -> setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
                }
                PairedBleDevice(
                    address = address.uppercase(),
                    name = sanitizeName(name, address),
                    detectedCapabilities = caps,
                    enabledDataTypes = caps
                )
            } else null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Failed to parse legacy paired device string: $encoded", e)
            null
        }
    }

    private fun parseCapabilities(raw: String): Set<SensorDataType> {
        return raw.split(",")
            .mapNotNull { token ->
                val trimmed = token.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                try {
                    SensorDataType.valueOf(trimmed)
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Unknown sensor data type token '$trimmed' encountered during capability parsing", e)
                    null
                }
            }
            .toSet()
    }
}
