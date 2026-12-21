package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareApiClientTest {

    private fun clientWithHandler(handler: (okhttp3.Request) -> Pair<Int, String>): ShareApiClient {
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
        return ShareApiClient(httpClient = okHttp, baseUrl = ShareConstants.US_BASE_URL)
    }

    @Test
    fun parseDexcomDate_handlesAllKnownFormats() {
        assertEquals(1700000000000L, ShareApiClient.parseDexcomDate("/Date(1700000000000-0500)/"))
        assertEquals(1700000000000L, ShareApiClient.parseDexcomDate("/Date(1700000000000+0200)/"))
        assertEquals(1700000000000L, ShareApiClient.parseDexcomDate("/Date(1700000000000)/"))
        assertEquals(1700000000000L, ShareApiClient.parseDexcomDate("Date(1700000000000-0500)"))
        assertEquals(1700000000000L, ShareApiClient.parseDexcomDate("Date(1700000000000)"))
        assertNull(ShareApiClient.parseDexcomDate(""))
        assertNull(ShareApiClient.parseDexcomDate("not-a-date"))
    }

    @Test
    fun authenticateAndLogin_twoStepFlow_returnsSessionId() = runBlocking {
        val visitedPaths = mutableListOf<String>()
        val client = clientWithHandler { req ->
            visitedPaths += req.url.encodedPath
            when {
                req.url.encodedPath.endsWith(ShareConstants.AUTHENTICATE) ->
                    200 to "\"11111111-1111-1111-1111-111111111111\""
                req.url.encodedPath.endsWith(ShareConstants.LOGIN_BY_ID) ->
                    200 to "\"22222222-2222-2222-2222-222222222222\""
                else -> 404 to ""
            }
        }

        val result = client.authenticateAndLogin("parent@example.com", "secret")

        assertTrue(result.isSuccess)
        assertEquals("22222222-2222-2222-2222-222222222222", result.getOrThrow())
        assertEquals(2, visitedPaths.size)
    }

    @Test
    fun authenticate_nullGuid_returnsAuthenticationException() = runBlocking {
        val client = clientWithHandler { _ ->
            200 to "\"00000000-0000-0000-0000-000000000000\""
        }

        val result = client.authenticate("user", "bad-pass")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.AuthenticationException)
    }

    @Test
    fun getLatestReadings_parsesDatesAndMapsTrends() = runBlocking {
        val responseJson = """
            [
              {
                "WT": "Date(1700000300000)",
                "ST": "Date(1700000300000)",
                "DT": "/Date(1700000300000-0500)/",
                "Value": 124,
                "Trend": "SingleUp"
              },
              {
                "WT": "Date(1700000000000)",
                "ST": "Date(1700000000000)",
                "DT": "Date(1700000000000-0500)",
                "Value": 112,
                "Trend": "Flat"
              }
            ]
        """.trimIndent()

        var capturedQuery: Map<String, String?> = emptyMap()
        val client = clientWithHandler { req ->
            capturedQuery = mapOf(
                "sessionId" to req.url.queryParameter("sessionId"),
                "minutes" to req.url.queryParameter("minutes"),
                "maxCount" to req.url.queryParameter("maxCount")
            )
            200 to responseJson
        }

        val result = client.getLatestReadings(
            sessionId = "22222222-2222-2222-2222-222222222222",
            minutes = 60,
            maxCount = 10
        )

        assertTrue(result.isSuccess)
        val readings = result.getOrThrow()
        assertEquals(2, readings.size)
        assertEquals(124, readings[0].value)
        assertEquals(1700000300000L, readings[0].timestamp)
        assertEquals(Trend.Up, readings[0].trend)
        assertEquals("/Date(1700000300000-0500)/", readings[0].rawDt)
        assertEquals(Trend.Flat, readings[1].trend)
        assertEquals("22222222-2222-2222-2222-222222222222", capturedQuery["sessionId"])
        assertEquals("60", capturedQuery["minutes"])
        assertEquals("10", capturedQuery["maxCount"])
    }

    @Test
    fun getLatestReadings_http401_returnsSessionExpiredException() = runBlocking {
        val client = clientWithHandler { _ -> 401 to "" }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.SessionExpiredException)
    }

    @Test
    fun getLatestReadings_dexcom500SessionIdNotFound_returnsSessionExpiredException() = runBlocking {
        val client = clientWithHandler { _ ->
            500 to """{"Code":"SessionIdNotFound","Message":"Session ID not found"}"""
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as? ShareApiException.SessionExpiredException
        assertEquals(500, ex?.httpCode)
        assertEquals("SessionIdNotFound", ex?.errorCode)
    }
}
