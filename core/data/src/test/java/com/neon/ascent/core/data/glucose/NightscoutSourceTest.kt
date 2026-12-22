package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class NightscoutSourceTest {

    private fun sourceWithHandler(
        config: NightscoutConfig? = NightscoutConfig(baseUrl = "https://my-ns.example.com"),
        recordedLogs: MutableList<String> = mutableListOf(),
        handler: (Request) -> Pair<Int, String>
    ): NightscoutSource {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val (code, body) = handler(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .build()
        return NightscoutSource(
            configProvider = { config },
            httpClient = okHttp,
            logger = { _, message -> recordedLogs += message }
        )
    }

    @Test
    fun fetchLatest_parsesSgvTimestampsDirectionsAndSortsNewestFirst() = runBlocking {
        val responseJson = """
            [
              {
                "_id": "a1",
                "sgv": 112,
                "date": 1700000000000,
                "dateString": "2023-11-14T22:13:20.000Z",
                "direction": "Flat",
                "trend": 4,
                "type": "sgv"
              },
              {
                "_id": "a2",
                "sgv": 146,
                "date": 1700000300000,
                "dateString": "2023-11-14T22:18:20.000Z",
                "direction": "SingleUp",
                "trend": 2,
                "type": "sgv"
              },
              {
                "_id": "a3",
                "sgv": 95,
                "date": 1699999700000,
                "trend": 5,
                "type": "sgv"
              }
            ]
        """.trimIndent()

        var capturedUrl: String? = null
        val source: GlucoseSource = sourceWithHandler { req ->
            capturedUrl = req.url.toString()
            200 to responseJson
        }

        val result = source.fetchLatest()

        assertTrue(result.isSuccess)
        val readings = result.getOrThrow()
        assertEquals(3, readings.size)
        assertEquals(146, readings[0].value)
        assertEquals(1700000300000L, readings[0].timestamp)
        assertEquals(Trend.Up, readings[0].trend)
        assertEquals("2023-11-14T22:18:20.000Z", readings[0].rawDt)

        assertEquals(112, readings[1].value)
        assertEquals(Trend.Flat, readings[1].trend)

        assertEquals(95, readings[2].value)
        assertEquals(Trend.FortyFiveDown, readings[2].trend)
        assertEquals("https://my-ns.example.com/api/v1/entries.json?count=12", capturedUrl)
    }

    @Test
    fun fetchLatest_convertsMmolToMgDl_whenUnitsIndicateMmol() = runBlocking {
        val responseJson = """
            [
              {"sgv": 6.5, "date": 1700000300000, "direction": "Flat", "units": "mmol/L"},
              {"sgv": 10.0, "date": 1700000000000, "direction": "FortyFiveUp", "units": "mmol"},
              {"sgv": 120, "date": 1699999700000, "direction": "Flat", "units": "mg/dl"}
            ]
        """.trimIndent()

        val source = sourceWithHandler { 200 to responseJson }
        val readings = source.fetchLatest().getOrThrow()

        assertEquals(3, readings.size)
        assertEquals(117, readings[0].value)
        assertEquals(180, readings[1].value)
        assertEquals(120, readings[2].value)
    }

    @Test
    fun fetchLatest_handlesIsoTimestampFallbacksAndFiltersNonSgvEntries() = runBlocking {
        val responseJson = """
            [
              {"sgv": 130, "dateString": "2023-11-14T22:18:20.000Z", "direction": "DoubleUp"},
              {"sgv": 125, "sysTime": "2023-11-14T17:13:20-05:00", "direction": "TripleDown"},
              {"sgv": 110, "date": 1700000000, "direction": "NOT COMPUTABLE"},
              {"sgv": 150, "date": 1700000600000, "type": "cal"},
              {"mbg": 115, "date": 1700000500000, "type": "mbg"},
              {"sgv": 0, "date": 1700000400000, "type": "sgv"},
              {"sgv": 118, "dateString": "not-a-timestamp"}
            ]
        """.trimIndent()

        val source = sourceWithHandler { 200 to responseJson }
        val readings = source.fetchLatest().getOrThrow()

        assertEquals(3, readings.size)
        assertEquals(130, readings[0].value)
        assertEquals(1700000300000L, readings[0].timestamp)
        assertEquals(Trend.DoubleUp, readings[0].trend)

        assertEquals(125, readings[1].value)
        assertEquals(1700000000000L, readings[1].timestamp)
        assertEquals(Trend.DoubleDown, readings[1].trend)

        assertEquals(110, readings[2].value)
        assertEquals(1700000000000L, readings[2].timestamp)
        assertEquals(Trend.None, readings[2].trend)
    }

    @Test
    fun fetchLatest_authModes_supportApiSecretHeaderPreHashedSha1AndQueryToken() = runBlocking {
        val plaintextSecret = "my-super-secret-nightscout-key"
        val expectedSha1 = NightscoutSource.sha1Hex(plaintextSecret)

        var capturedHeader: String? = null
        var capturedToken: String? = null

        val plainSource = sourceWithHandler(
            config = NightscoutConfig(
                baseUrl = "https://my-ns.example.com",
                apiSecret = plaintextSecret
            )
        ) { req ->
            capturedHeader = req.header("api-secret")
            capturedToken = req.url.queryParameter("token")
            200 to "[]"
        }
        assertTrue(plainSource.fetchLatest().isSuccess)
        assertEquals(expectedSha1, capturedHeader)
        assertNull(capturedToken)

        val preHashedSource = sourceWithHandler(
            config = NightscoutConfig(
                baseUrl = "https://my-ns.example.com",
                apiSecret = expectedSha1.uppercase()
            )
        ) { req ->
            capturedHeader = req.header("api-secret")
            capturedToken = req.url.queryParameter("token")
            200 to "[]"
        }
        assertTrue(preHashedSource.fetchLatest().isSuccess)
        assertEquals(expectedSha1, capturedHeader)
        assertNull(capturedToken)

        val accessToken = "viewer-0123456789abcdef"
        val tokenSource = sourceWithHandler(
            config = NightscoutConfig(
                baseUrl = "https://my-ns.example.com",
                apiSecret = accessToken
            )
        ) { req ->
            capturedHeader = req.header("api-secret")
            capturedToken = req.url.queryParameter("token")
            200 to "[]"
        }
        assertTrue(tokenSource.fetchLatest().isSuccess)
        assertNull(capturedHeader)
        assertEquals(accessToken, capturedToken)
    }

    @Test
    fun buildEntriesUrl_normalizesBaseUrlsAndRejectsBadUrls() {
        assertEquals(
            "https://my-ns.example.com/api/v1/entries.json?count=12",
            NightscoutSource.buildEntriesUrl("https://my-ns.example.com/").toString()
        )
        assertEquals(
            "https://my-ns.example.com/api/v1/entries.json?count=12",
            NightscoutSource.buildEntriesUrl("https://my-ns.example.com/api/v1/entries.json").toString()
        )
        assertEquals(
            "https://example.com/nightscout/api/v1/entries.json?count=6",
            NightscoutSource.buildEntriesUrl("https://example.com/nightscout/api/v1", count = 6).toString()
        )
        assertEquals(
            "https://my-ns.example.com/api/v1/entries.json?count=12&token=reader-0123456789abcdef",
            NightscoutSource.buildEntriesUrl("https://my-ns.example.com/?token=reader-0123456789abcdef").toString()
        )

        val badUrls = listOf(
            "",
            "   ",
            "my-ns.example.com",
            "ftp://my-ns.example.com",
            "https://my ns.example.com",
            "https://"
        )
        for (badUrl in badUrls) {
            val source = sourceWithHandler(config = NightscoutConfig(baseUrl = badUrl)) {
                error("Should not issue HTTP request for bad URL: $badUrl")
            }
            val result = runBlocking { source.fetchLatest() }
            assertTrue("Expected failure for '$badUrl'", result.isFailure)
            assertTrue(
                "Expected InvalidUrlException for '$badUrl' but got ${result.exceptionOrNull()}",
                result.exceptionOrNull() is NightscoutApiException.InvalidUrlException
            )
        }
    }

    @Test
    fun fetchLatest_handles401TimeoutNetworkErrorEmptyAndMalformedJsonCleanly() = runBlocking {
        val unauthorizedSource = sourceWithHandler { 401 to """{"status":401,"message":"Unauthorized"}""" }
        val authResult = unauthorizedSource.fetchLatest()
        assertTrue(authResult.isFailure)
        val authEx = authResult.exceptionOrNull() as? NightscoutApiException.AuthenticationException
        assertEquals(401, authEx?.httpCode)

        val timeoutSource = sourceWithHandler { throw SocketTimeoutException("Read timed out") }
        val timeoutResult = timeoutSource.fetchLatest()
        assertTrue(timeoutResult.isFailure)
        val timeoutEx = timeoutResult.exceptionOrNull() as? NightscoutApiException.NetworkException
        assertEquals(true, timeoutEx?.isTimeout)

        val networkSource = sourceWithHandler { throw IOException("Connection refused") }
        val networkResult = networkSource.fetchLatest()
        assertTrue(networkResult.isFailure)
        val networkEx = networkResult.exceptionOrNull() as? NightscoutApiException.NetworkException
        assertEquals(false, networkEx?.isTimeout)

        val emptyArraySource = sourceWithHandler { 200 to "[]" }
        assertEquals(emptyList<Any>(), emptyArraySource.fetchLatest().getOrThrow())

        val blankBodySource = sourceWithHandler { 200 to "   " }
        assertEquals(emptyList<Any>(), blankBodySource.fetchLatest().getOrThrow())

        val malformedSource = sourceWithHandler { 200 to "<html>Service Unavailable</html>" }
        val malformedResult = malformedSource.fetchLatest()
        assertTrue(malformedResult.isFailure)
        assertTrue(malformedResult.exceptionOrNull() is NightscoutApiException.ParseException)
    }

    @Test
    fun secretsAreNeverLoggedOrExposedInToString() = runBlocking {
        val secret = "ultra-secret-nightscout-passphrase"
        val hashed = NightscoutSource.sha1Hex(secret)
        val token = "reader-a1b2c3d4e5f60718"
        val logs = mutableListOf<String>()

        val configWithSecret = NightscoutConfig(
            baseUrl = "https://my-ns.example.com/?token=$token",
            apiSecret = secret
        )
        assertFalse(configWithSecret.toString().contains(secret))
        assertFalse(configWithSecret.toString().contains(token))

        val failingSource = sourceWithHandler(
            config = configWithSecret,
            recordedLogs = logs
        ) { 401 to """{"message":"Denied for api-secret=$hashed token=$token"}""" }
        failingSource.fetchLatest()

        val allLogs = logs.joinToString("\n")
        assertFalse(allLogs.contains(secret))
        assertFalse(allLogs.contains(hashed))
        assertFalse(allLogs.contains(token))
    }
}
