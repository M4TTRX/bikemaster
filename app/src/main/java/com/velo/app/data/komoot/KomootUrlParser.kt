package com.velo.app.data.komoot

object KomootUrlParser {
    // Matches komoot domain and /tour/{id} pattern, optionally preceded by subpaths like language or user segments
    private val KOMOOT_URL_REGEX = Regex(
        """(?:https?://)?(?:[a-zA-Z0-9.-]+\.)?komoot\.[a-z]{2,3}(?:\.[a-z]{2})?(?:/[a-zA-Z0-9_-]+)*/tour/(\d+)""",
        RegexOption.IGNORE_CASE
    )

    // Matches share_token query parameter in a URL or query string
    private val SHARE_TOKEN_REGEX = Regex(
        """[?&]share_token=([^&\s#]+)""",
        RegexOption.IGNORE_CASE
    )

    private val DIGITS_WITH_OPTIONAL_TOKEN_REGEX = Regex(
        """^(?:(?:tour/|tour\s*#?|#))?(\d+)/?(?:[?&]share_token=([^&\s#]+))?/?$""",
        RegexOption.IGNORE_CASE
    )

    private fun String.stripTrailingPunctuation(): String {
        var end = length
        while (end > 0 && isTrailingPunctuation(this[end - 1])) {
            end--
        }
        return substring(0, end)
    }

    private fun isTrailingPunctuation(c: Char): Boolean =
        c == '.' || c == ',' || c == ')' || c == '>' || c == ']' || c == '}' ||
            c == ';' || c == '!' || c == '"' || c == '\'' || c == '`' || c == '/'

    fun parse(text: String?): KomootTourRef? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val urlMatch = KOMOOT_URL_REGEX.find(trimmed)
        return if (urlMatch != null) {
            val tourId = urlMatch.groupValues[1]
            val urlSubstr = trimmed.substring(urlMatch.range.first).takeWhile { !it.isWhitespace() }
            val tokenMatch = SHARE_TOKEN_REGEX.find(urlSubstr)
            val shareToken = tokenMatch?.groupValues?.get(1)
                ?.stripTrailingPunctuation()
                ?.takeIf { it.isNotBlank() }
            KomootTourRef(tourId = tourId, shareToken = shareToken)
        } else {
            val digitsMatch = DIGITS_WITH_OPTIONAL_TOKEN_REGEX.matchEntire(trimmed)
            if (digitsMatch != null) {
                val tourId = digitsMatch.groupValues[1]
                val shareToken = digitsMatch.groupValues.getOrNull(2)
                    ?.stripTrailingPunctuation()
                    ?.takeIf { it.isNotBlank() }
                KomootTourRef(tourId = tourId, shareToken = shareToken)
            } else {
                null
            }
        }
    }

    /**
     * Extracts a clean URL (or tour ID) substring from free-form text if present.
     */
    fun extractUrlOrId(text: String?): String? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val urlMatch = KOMOOT_URL_REGEX.find(trimmed)
        return if (urlMatch != null) {
            trimmed.substring(urlMatch.range.first).takeWhile { !it.isWhitespace() }
                .stripTrailingPunctuation()
        } else {
            val digitsMatch = DIGITS_WITH_OPTIONAL_TOKEN_REGEX.matchEntire(trimmed)
            if (digitsMatch != null) {
                val tourId = digitsMatch.groupValues[1]
                val token = digitsMatch.groupValues.getOrNull(2)
                    ?.stripTrailingPunctuation()
                    ?.takeIf { it.isNotBlank() }
                if (token != null) "$tourId?share_token=$token" else tourId
            } else {
                null
            }
        }
    }
}

