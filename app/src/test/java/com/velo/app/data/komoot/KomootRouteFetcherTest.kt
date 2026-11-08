package com.velo.app.data.komoot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class KomootRouteFetcherTest {

    private val testDispatcher = Dispatchers.IO

    private class FakeHttpURLConnection(
        url: URL,
        private val code: Int,
        private val responseBody: String = "",
        private val errorBody: String = "",
        private val failureException: Throwable? = null
    ) : HttpURLConnection(url) {
        var disconnected = false
        val capturedHeaders = mutableMapOf<String, String>()

        override fun connect() {
            failureException?.let { throw it }
        }

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int {
            failureException?.let { throw it }
            return code
        }

        override fun getInputStream(): InputStream {
            if (code !in 200..299) throw IOException("HTTP $code")
            return ByteArrayInputStream(responseBody.toByteArray())
        }

        override fun getErrorStream(): InputStream? {
            return if (errorBody.isNotEmpty()) ByteArrayInputStream(errorBody.toByteArray()) else null
        }

        override fun setRequestProperty(key: String, value: String) {
            capturedHeaders[key] = value
        }
    }

    @Test
    fun buildEndpointUrlWithoutTokenProducesCorrectUrl() {
        val url = DefaultKomootRouteFetcher.buildEndpointUrl("3353470157", null)
        assertEquals(
            "https://api.komoot.de/v007/tours/3353470157?_embedded=coordinates",
            url
        )
    }

    @Test
    fun buildEndpointUrlWithTokenAndTrimsWhitespace() {
        val url = DefaultKomootRouteFetcher.buildEndpointUrl("  3353470157  ", "  token123  ")
        assertEquals(
            "https://api.komoot.de/v007/tours/3353470157?_embedded=coordinates&share_token=token123",
            url
        )
    }

    @Test
    fun buildEndpointUrlUrlEncodesSpecialCharactersInToken() {
        val url = DefaultKomootRouteFetcher.buildEndpointUrl("123", "token with space&symbol")
        assertTrue(url.contains("share_token=token+with+space%26symbol"))
    }

    @Test
    fun buildEndpointUrlDoesNotDoubleEncodePercentEncodedTokens() {
        // If token already contains percent-encoded characters like %2B (+), it must not become %252B
        val url = DefaultKomootRouteFetcher.buildEndpointUrl("123", "token%2Bspecial%3Dvalue")
        assertTrue("Token must not be double encoded to %25", !url.contains("%252B"))
        assertTrue("Token should preserve decoded content encoded properly", url.contains("token%2Bspecial%3Dvalue"))
    }

    @Test
    fun fetchRouteSuccessParsesRouteAndDisconnects() = runBlocking {
        val sampleJson = """
        {
            "id": 55555,
            "name": "Alpine Ascent",
            "_embedded": {
                "coordinates": {
                    "items": [
                        { "lat": 45.0, "lng": 6.0, "alt": 1000.0 },
                        { "lat": 45.01, "lng": 6.01, "alt": 1050.0 }
                    ]
                }
            }
        }
        """.trimIndent()

        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(url, code = 200, responseBody = sampleJson).also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("55555", "sampleToken")
        assertTrue(result.isSuccess)

        val route = result.getOrNull()
        assertEquals("komoot-55555", route?.id)
        assertEquals("Alpine Ascent", route?.name)
        assertEquals("KOMOOT", route?.sourceType)

        // Verify request properties
        assertEquals("application/hal+json, application/json", createdConnection?.capturedHeaders?.get("Accept"))
        assertEquals("Velo/1.0 (Android Bike Computer)", createdConnection?.capturedHeaders?.get("User-Agent"))

        // Verify connection was disconnected
        assertTrue("HttpURLConnection must be disconnected after fetch", createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteNotFoundReturnsFailureAndDisconnects() = runBlocking {
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(url, code = 404, errorBody = "Tour not found").also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("99999", null)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("not found") == true)
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteForbiddenReturnsShareTokenGuidanceAndDisconnects() = runBlocking {
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(url, code = 403, errorBody = "Forbidden").also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("88888", null)
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("Error message should mention share_token", message.contains("share_token"))
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteNetworkErrorReturnsFailureAndDisconnects() = runBlocking {
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(
                    url,
                    code = 200,
                    failureException = IOException("Simulated network connection failure")
                ).also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("77777", null)
        assertTrue(result.isFailure)
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteSecurityExceptionReturnsFailureAndDisconnects() = runBlocking {
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(
                    url,
                    code = 200,
                    failureException = SecurityException("Simulated permission denied")
                ).also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("66666", null)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteHtmlErrorResponseIsSanitizedAndNotDumpedIntoMessage() = runBlocking {
        val html502 = "<html><head><title>502 Bad Gateway</title></head><body><h1>Bad Gateway</h1>" +
            "<div>" + "x".repeat(500) + "</div></body></html>"
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(url, code = 502, errorBody = html502).also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("555", null)
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertFalse("Raw HTML document must not be dumped into error message", msg.contains("<html>"))
        assertEquals("Komoot API returned HTTP 502.", msg)
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun fetchRouteIllegalStateExceptionReturnsFailureAndDisconnects() = runBlocking {
        var createdConnection: FakeHttpURLConnection? = null
        val fetcher = DefaultKomootRouteFetcher(
            ioDispatcher = testDispatcher,
            urlOpener = { url ->
                FakeHttpURLConnection(
                    url,
                    code = 200,
                    failureException = IllegalStateException("Simulated illegal connection state")
                ).also {
                    createdConnection = it
                }
            }
        )

        val result = fetcher.fetchRoute("444", null)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertTrue(createdConnection?.disconnected == true)
    }

    @Test
    fun buildEndpointUrlSanitizesTourIdPrefixesAndSpecialCharacters() {
        val hashUrl = DefaultKomootRouteFetcher.buildEndpointUrl("#3353470157", null)
        assertEquals("https://api.komoot.de/v007/tours/3353470157?_embedded=coordinates", hashUrl)

        val tourUrl = DefaultKomootRouteFetcher.buildEndpointUrl("tour/3353470157", null)
        assertEquals("https://api.komoot.de/v007/tours/3353470157?_embedded=coordinates", tourUrl)

        val spacedUrl = DefaultKomootRouteFetcher.buildEndpointUrl("  # 3353470157  ", null)
        assertEquals("https://api.komoot.de/v007/tours/3353470157?_embedded=coordinates", spacedUrl)
    }
}
