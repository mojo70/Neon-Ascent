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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class ShareApiClientTest {

    private fun clientWithHandler(
        retryBackoffMillis: List<Long> = listOf(10L, 20L),
        recordedDelays: MutableList<Long> = mutableListOf(),
        recordedLogs: MutableList<String> = mutableListOf(),
        handler: (okhttp3.Request) -> Pair<Int, String>
    ): ShareApiClient {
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
        return ShareApiClient(
            httpClient = okHttp,
            baseUrl = ShareConstants.US_BASE_URL,
            retryBackoffMillis = retryBackoffMillis,
            delayMillis = { ms -> recordedDelays += ms },
            logger = { _, message -> recordedLogs += message }
        )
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
    fun authenticate_on401AuthFailure_doesNotRetry() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(recordedDelays = delays) { _ ->
            attempts++
            401 to """{"Code":"AccountPasswordInvalid","Message":"Invalid credentials"}"""
        }

        val result = client.authenticate("user@example.com", "wrong-password")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.AuthenticationException)
        assertEquals(1, attempts)
        assertTrue(delays.isEmpty())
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
    fun getLatestReadings_http401_returnsSessionExpiredExceptionWithoutTransientRetry() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(recordedDelays = delays) { _ ->
            attempts++
            401 to ""
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.SessionExpiredException)
        assertEquals(1, attempts)
        assertTrue(delays.isEmpty())
    }

    @Test
    fun getLatestReadings_dexcom500SessionIdNotFound_returnsSessionExpiredException() = runBlocking {
        var attempts = 0
        val client = clientWithHandler { _ ->
            attempts++
            500 to """{"Code":"SessionIdNotFound","Message":"Session ID not found"}"""
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as? ShareApiException.SessionExpiredException
        assertEquals(500, ex?.httpCode)
        assertEquals("SessionIdNotFound", ex?.errorCode)
        assertEquals(1, attempts)
    }

    @Test
    fun getLatestReadings_on401WithReauth_reauthenticatesOnceAndRetries() = runBlocking {
        var reauthCalls = 0
        val seenSessions = mutableListOf<String?>()
        val client = clientWithHandler { req ->
            val sid = req.url.queryParameter("sessionId")
            seenSessions += sid
            if (sid == "22222222-2222-2222-2222-222222222222") {
                401 to ""
            } else {
                200 to """[{"WT":"Date(1700000300000)","ST":"Date(1700000300000)","DT":"Date(1700000300000-0500)","Value":119,"Trend":"Flat"}]"""
            }
        }

        val result = client.getLatestReadings(
            sessionId = "22222222-2222-2222-2222-222222222222",
            reauthenticate = {
                reauthCalls++
                Result.success("33333333-3333-3333-3333-333333333333")
            }
        )

        assertTrue(result.isSuccess)
        assertEquals(1, reauthCalls)
        assertEquals(
            listOf("22222222-2222-2222-2222-222222222222", "33333333-3333-3333-3333-333333333333"),
            seenSessions
        )
        assertEquals(119, result.getOrThrow().single().value)
    }

    @Test
    fun getLatestReadings_whenReauthRetryAlso401_doesNotLoop() = runBlocking {
        var reauthCalls = 0
        var requestCalls = 0
        val client = clientWithHandler { _ ->
            requestCalls++
            401 to ""
        }

        val result = client.getLatestReadings(
            sessionId = "22222222-2222-2222-2222-222222222222",
            reauthenticate = {
                reauthCalls++
                Result.success("33333333-3333-3333-3333-333333333333")
            }
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.SessionExpiredException)
        assertEquals(1, reauthCalls)
        assertEquals(2, requestCalls)
    }

    @Test
    fun getLatestReadings_onTransientTimeoutThenSuccess_retriesWithBackoff() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(
            retryBackoffMillis = listOf(500L, 1_500L),
            recordedDelays = delays
        ) { _ ->
            attempts++
            if (attempts == 1) {
                throw SocketTimeoutException("Read timed out")
            }
            200 to """[{"WT":"Date(1700000300000)","ST":"Date(1700000300000)","DT":"Date(1700000300000-0500)","Value":108,"Trend":"Flat"}]"""
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isSuccess)
        assertEquals(2, attempts)
        assertEquals(listOf(500L), delays)
        assertEquals(108, result.getOrThrow().single().value)
    }

    @Test
    fun getLatestReadings_onRepeatedSocketTimeout_returnsTimeoutNetworkException() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(
            retryBackoffMillis = listOf(500L, 1_500L),
            recordedDelays = delays
        ) { _ ->
            attempts++
            throw SocketTimeoutException("Connect timed out")
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as? ShareApiException.NetworkException
        assertTrue(ex != null)
        assertTrue(ex!!.isTimeout)
        assertEquals(3, attempts)
        assertEquals(listOf(500L, 1_500L), delays)
    }

    @Test
    fun getLatestReadings_onRepeatedIOException_returnsClearNetworkException() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(
            retryBackoffMillis = listOf(250L, 750L),
            recordedDelays = delays
        ) { _ ->
            attempts++
            throw IOException("Connection reset by peer")
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as? ShareApiException.NetworkException
        assertTrue(ex != null)
        assertFalse(ex!!.isTimeout)
        assertEquals(3, attempts)
        assertEquals(listOf(250L, 750L), delays)
    }

    @Test
    fun getLatestReadings_onTransient503ThenSuccess_retriesAndRecovers() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val client = clientWithHandler(
            retryBackoffMillis = listOf(500L, 1_500L),
            recordedDelays = delays
        ) { _ ->
            attempts++
            if (attempts <= 2) {
                503 to """{"Code":"ServiceUnavailable","Message":"Try again"}"""
            } else {
                200 to "[]"
            }
        }

        val result = client.getLatestReadings("22222222-2222-2222-2222-222222222222")

        assertTrue(result.isSuccess)
        assertEquals(3, attempts)
        assertEquals(listOf(500L, 1_500L), delays)
        assertTrue(result.getOrThrow().isEmpty())
    }

    @Test
    fun loggingAndErrors_neverExposeCredentialsOrSessionIds() = runBlocking {
        val secretUser = "super.secret.user@example.com"
        val secretPass = "MyUltraSecretPass!99"
        val secretAccountId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val secretSessionId = "12345678-1234-1234-1234-1234567890ab"
        val logs = mutableListOf<String>()

        val authRequestStr = ShareAuthRequest(secretUser, secretPass).toString()
        val loginRequestStr = ShareLoginByIdRequest(secretAccountId, secretPass).toString()
        assertFalse(authRequestStr.contains(secretUser))
        assertFalse(authRequestStr.contains(secretPass))
        assertFalse(loginRequestStr.contains(secretAccountId))
        assertFalse(loginRequestStr.contains(secretPass))

        val client = clientWithHandler(
            retryBackoffMillis = emptyList(),
            recordedLogs = logs
        ) { req ->
            when {
                req.url.encodedPath.endsWith(ShareConstants.AUTHENTICATE) ->
                    200 to "\"$secretAccountId\""
                req.url.encodedPath.endsWith(ShareConstants.LOGIN_BY_ID) ->
                    200 to "\"$secretSessionId\""
                req.url.encodedPath.endsWith(ShareConstants.READ_GLUCOSE) ->
                    500 to """{"Code":"SessionIdNotFound","Message":"Session $secretSessionId invalid for ?sessionId=$secretSessionId"}"""
                else -> 404 to ""
            }
        }

        val sessionId = client.authenticateAndLogin(secretUser, secretPass).getOrThrow()
        val readResult = client.getLatestReadings(sessionId)

        assertTrue(readResult.isFailure)
        val errorMessage = readResult.exceptionOrNull()?.message.orEmpty()
        val combinedOutput = (logs + errorMessage).joinToString("\n")

        assertFalse("Username leaked: $combinedOutput", combinedOutput.contains(secretUser))
        assertFalse("Password leaked: $combinedOutput", combinedOutput.contains(secretPass))
        assertFalse("AccountId leaked: $combinedOutput", combinedOutput.contains(secretAccountId))
        assertFalse("SessionId leaked: $combinedOutput", combinedOutput.contains(secretSessionId))
    }
}
