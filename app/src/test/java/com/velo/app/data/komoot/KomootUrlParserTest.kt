package com.velo.app.data.komoot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KomootUrlParserTest {

    @Test
    fun rawUrlWithShareTokenAndParamsExtractsIdAndToken() {
        val url = "https://www.komoot.com/tour/3353470157?ref=aso&" +
            "share_token=amRJiYfSKvQ5g7aEJYTbNKdIntGfvZNlAgiRAHAJXORlOlbqlR&t_s=referral&t_cid=route_share"
        val ref = KomootUrlParser.parse(url)

        assertNotNull(ref)
        assertEquals("3353470157", ref?.tourId)
        assertEquals("amRJiYfSKvQ5g7aEJYTbNKdIntGfvZNlAgiRAHAJXORlOlbqlR", ref?.shareToken)
    }

    @Test
    fun localizedDeDomainWithoutTokenExtractsId() {
        val url = "https://komoot.de/tour/123456789"
        val ref = KomootUrlParser.parse(url)

        assertNotNull(ref)
        assertEquals("123456789", ref?.tourId)
        assertNull(ref?.shareToken)
    }

    @Test
    fun localizedFrDomainWithShareTokenExtractsIdAndToken() {
        val url = "https://www.komoot.fr/tour/987654321?share_token=fr_sample_token_xyz"
        val ref = KomootUrlParser.parse(url)

        assertNotNull(ref)
        assertEquals("987654321", ref?.tourId)
        assertEquals("fr_sample_token_xyz", ref?.shareToken)
    }

    @Test
    fun localizedNlDomainWithTrailingSlashExtractsId() {
        val url = "http://komoot.nl/tour/555444/"
        val ref = KomootUrlParser.parse(url)

        assertNotNull(ref)
        assertEquals("555444", ref?.tourId)
        assertNull(ref?.shareToken)
    }

    @Test
    fun localizedItDomainWithPathLanguagePrefixExtractsIdAndToken() {
        val url = "https://www.komoot.it/it/tour/777888?share_token=it_token_123"
        val ref = KomootUrlParser.parse(url)

        assertNotNull(ref)
        assertEquals("777888", ref?.tourId)
        assertEquals("it_token_123", ref?.shareToken)
    }

    @Test
    fun multiLineSharedTextBlockFromKomootAppExtractsIdAndToken() {
        val text = """
            Check out my tour on komoot!
            Col du Galibier Gravel: https://www.komoot.com/tour/3353470157?ref=aso&share_token=amRJiYfSKvQ5g7aEJYTbNKdIntGfvZNlAgiRAHAJXORlOlbqlR
            Hope you enjoy!
        """.trimIndent()
        val ref = KomootUrlParser.parse(text)

        assertNotNull(ref)
        assertEquals("3353470157", ref?.tourId)
        assertEquals("amRJiYfSKvQ5g7aEJYTbNKdIntGfvZNlAgiRAHAJXORlOlbqlR", ref?.shareToken)
    }

    @Test
    fun multiLineSharedTextGermanExtractsId() {
        val text = """
            Schau dir meine Tour auf komoot an:
            https://komoot.de/tour/44332211
            Gute Fahrt!
        """.trimIndent()
        val ref = KomootUrlParser.parse(text)

        assertNotNull(ref)
        assertEquals("44332211", ref?.tourId)
        assertNull(ref?.shareToken)
    }

    @Test
    fun digitsOnlyTourIdExtractsId() {
        val ref = KomootUrlParser.parse("3353470157")
        assertNotNull(ref)
        assertEquals("3353470157", ref?.tourId)
        assertNull(ref?.shareToken)
    }

    @Test
    fun whitespaceAroundInputIsHandled() {
        val ref = KomootUrlParser.parse("   https://komoot.com/tour/12345   ")
        assertNotNull(ref)
        assertEquals("12345", ref?.tourId)
        assertNull(ref?.shareToken)
    }

    @Test
    fun digitsWithShareTokenExtractsBoth() {
        val ref = KomootUrlParser.parse("3353470157?share_token=customToken123")
        assertNotNull(ref)
        assertEquals("3353470157", ref?.tourId)
        assertEquals("customToken123", ref?.shareToken)
    }

    @Test
    fun shareTokenScopedToKomootUrlWhenTextContainsOtherUrls() {
        val text = "Check https://example.com/page?share_token=unrelatedToken and https://komoot.com/tour/99999"
        val ref = KomootUrlParser.parse(text)
        assertNotNull(ref)
        assertEquals("99999", ref?.tourId)
        assertNull("Share token from external URL must not be associated with Komoot tour", ref?.shareToken)
    }

    @Test
    fun shareTokenWithTrailingSentencePunctuationStripsPunctuation() {
        val textWithDot = "Tour link: https://www.komoot.com/tour/112233?share_token=tokenWithDot."
        val refDot = KomootUrlParser.parse(textWithDot)
        assertEquals("tokenWithDot", refDot?.shareToken)

        val textWithParen = "(https://www.komoot.com/tour/112233?share_token=tokenWithParen)"
        val refParen = KomootUrlParser.parse(textWithParen)
        assertEquals("tokenWithParen", refParen?.shareToken)
    }

    @Test
    fun urlWithUserSubpathExtractsId() {
        val url = "https://www.komoot.com/user/john_doe/tour/887766?share_token=userToken"
        val ref = KomootUrlParser.parse(url)
        assertNotNull(ref)
        assertEquals("887766", ref?.tourId)
        assertEquals("userToken", ref?.shareToken)
    }

    @Test
    fun extractUrlOrIdExtractsCleanUrlFromMultiLineText() {
        val multiLine = """
            Hey check out this ride:
            https://www.komoot.com/tour/3353470157?ref=aso&share_token=secret123.
            See you tomorrow!
        """.trimIndent()
        val extracted = KomootUrlParser.extractUrlOrId(multiLine)
        assertEquals(
            "https://www.komoot.com/tour/3353470157?ref=aso&share_token=secret123",
            extracted
        )

        assertEquals("12345", KomootUrlParser.extractUrlOrId("12345"))
        assertNull(KomootUrlParser.extractUrlOrId("Random text with no link"))
    }

    @Test
    fun localizedUkDomainWithShareTokenExtractsIdAndToken() {
        val url = "https://www.komoot.co.uk/tour/3353470157?share_token=uk_token_999"
        val ref = KomootUrlParser.parse(url)
        assertNotNull(ref)
        assertEquals("3353470157", ref?.tourId)
        assertEquals("uk_token_999", ref?.shareToken)
    }

    @Test
    fun quotedAndBracedUrlsStripQuotesAndBraces() {
        val doubleQuoted = "\"https://www.komoot.com/tour/112233?share_token=tokenWithQuote\""
        val refDouble = KomootUrlParser.parse(doubleQuoted)
        assertEquals("112233", refDouble?.tourId)
        assertEquals("tokenWithQuote", refDouble?.shareToken)

        val singleQuoted = "'https://www.komoot.com/tour/112233?share_token=tokenWithSingleQuote'"
        val refSingle = KomootUrlParser.parse(singleQuoted)
        assertEquals("112233", refSingle?.tourId)
        assertEquals("tokenWithSingleQuote", refSingle?.shareToken)

        val backticked = "`https://www.komoot.com/tour/112233?share_token=tokenWithBacktick`"
        val refBacktick = KomootUrlParser.parse(backticked)
        assertEquals("112233", refBacktick?.tourId)
        assertEquals("tokenWithBacktick", refBacktick?.shareToken)

        val braced = "{\"url\":\"https://www.komoot.com/tour/112233?share_token=tokenWithBrace\"}"
        val refBraced = KomootUrlParser.parse(braced)
        assertEquals("112233", refBraced?.tourId)
        assertEquals("tokenWithBrace", refBraced?.shareToken)
    }

    @Test
    fun tourIdPrefixesAreHandled() {
        val hashPrefix = KomootUrlParser.parse("#3353470157")
        assertEquals("3353470157", hashPrefix?.tourId)

        val tourSlash = KomootUrlParser.parse("tour/3353470157?share_token=token123")
        assertEquals("3353470157", tourSlash?.tourId)
        assertEquals("token123", tourSlash?.shareToken)

        val tourSpace = KomootUrlParser.parse("Tour #3353470157")
        assertEquals("3353470157", tourSpace?.tourId)
    }

    @Test
    fun trailingSlashInTourIdAndUrlHandled() {
        val slashId = KomootUrlParser.parse("3353470157/")
        assertEquals("3353470157", slashId?.tourId)

        val tourSlash = KomootUrlParser.parse("tour/3353470157/")
        assertEquals("3353470157", tourSlash?.tourId)

        val hashSlash = KomootUrlParser.parse("#3353470157/")
        assertEquals("3353470157", hashSlash?.tourId)

        val urlSlash = KomootUrlParser.parse("https://komoot.com/tour/3353470157/?share_token=abc/")
        assertEquals("3353470157", urlSlash?.tourId)
        assertEquals("abc", urlSlash?.shareToken)
    }

    @Test
    fun urlWithoutSchemeAndAdditionalEuropeanDomainsExtractsId() {
        val noScheme = KomootUrlParser.parse("www.komoot.com/tour/12345")
        assertEquals("12345", noScheme?.tourId)

        val atDomain = KomootUrlParser.parse("https://komoot.at/tour/111222")
        assertEquals("111222", atDomain?.tourId)

        val chDomain = KomootUrlParser.parse("https://www.komoot.ch/tour/333444")
        assertEquals("333444", chDomain?.tourId)

        val plDomain = KomootUrlParser.parse("https://komoot.pl/tour/555666")
        assertEquals("555666", plDomain?.tourId)
    }

    @Test
    fun invalidAndNonKomootUrlsReturnNull() {
        assertNull(KomootUrlParser.parse(null))
        assertNull(KomootUrlParser.parse(""))
        assertNull(KomootUrlParser.parse("   "))
        assertNull(KomootUrlParser.parse("https://strava.com/routes/12345"))
        assertNull(KomootUrlParser.parse("Random text without any tour link"))
        assertNull(KomootUrlParser.parse("https://komoot.com/discover"))
        assertNull(KomootUrlParser.parse("https://komoot.evilcorp.com/tour/12345"))
    }
}

