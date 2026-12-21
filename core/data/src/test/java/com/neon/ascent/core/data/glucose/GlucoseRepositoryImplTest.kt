package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

class GlucoseRepositoryImplTest {

    private class FakeGlucoseDao : GlucoseDao {
        private val store = MutableStateFlow<Map<Long, GlucoseReadingEntity>>(emptyMap())

        override suspend fun insert(reading: GlucoseReadingEntity) {
            store.value = store.value + (reading.timestamp to reading)
        }

        override suspend fun insertAll(readings: List<GlucoseReadingEntity>) {
            store.value = store.value + readings.associateBy { it.timestamp }
        }

        override fun getLatest(): Flow<GlucoseReadingEntity?> =
            store.map { map -> map.values.maxByOrNull { it.timestamp } }

        override fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            store.map { map ->
                map.values
                    .filter { it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override suspend fun deleteOlderThan(timestamp: Long) {
            store.value = store.value.filterKeys { it >= timestamp }
        }
    }

    private class InMemoryDexcomCredentialStore(
        initialUsername: String? = null,
        initialPassword: String? = null,
        initialAccountId: String? = null,
        initialSessionId: String? = null
    ) : DexcomCredentialStore {
        private var username: String? = initialUsername
        private var password: String? = initialPassword
        private var accountId: String? = initialAccountId
        private var sessionId: String? = initialSessionId

        override fun save(username: String, password: String) {
            this.username = username.trim()
            this.password = password
            accountId = null
            sessionId = null
        }

        override fun getUsername(): String? = username?.takeIf { it.isNotBlank() }
        override fun getPassword(): String? = password?.takeIf { it.isNotBlank() }

        override fun clear() {
            username = null
            password = null
            accountId = null
            sessionId = null
        }

        override fun getAccountId(): String? = accountId
        override fun saveAccountId(accountId: String) {
            this.accountId = accountId
        }

        override fun getSessionId(): String? = sessionId
        override fun saveSessionId(sessionId: String) {
            this.sessionId = sessionId
        }

        override fun clearSession() {
            sessionId = null
        }
    }

    private fun shareClient(handler: (okhttp3.Request) -> Pair<Int, String>): ShareApiClient {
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
        return ShareApiClient(
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            baseUrl = ShareConstants.US_BASE_URL
        )
    }

    @Test
    fun refresh_establishesSession_persistsReadings_andServesHistory() = runBlocking {
        val now = 1700010000000L
        val dao = FakeGlucoseDao()
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret"
        )
        val client = shareClient { req ->
            when {
                req.url.encodedPath.endsWith(ShareConstants.AUTHENTICATE) ->
                    200 to "\"11111111-1111-1111-1111-111111111111\""
                req.url.encodedPath.endsWith(ShareConstants.LOGIN_BY_ID) ->
                    200 to "\"22222222-2222-2222-2222-222222222222\""
                req.url.encodedPath.endsWith(ShareConstants.READ_GLUCOSE) ->
                    200 to """
                        [
                          {"WT":"Date(${now - 60_000})","ST":"Date(${now - 60_000})","DT":"Date(${now - 60_000}-0500)","Value":118,"Trend":"Flat"},
                          {"WT":"Date(${now - 4 * 3_600_000})","ST":"Date(${now - 4 * 3_600_000})","DT":"Date(${now - 4 * 3_600_000}-0500)","Value":102,"Trend":"FortyFiveUp"}
                        ]
                    """.trimIndent()
                else -> 404 to ""
            }
        }
        val repo = GlucoseRepositoryImpl(client, dao, creds, nowMillis = { now })

        val result = repo.refresh()

        assertTrue(result.isSuccess)
        assertEquals("11111111-1111-1111-1111-111111111111", creds.getAccountId())
        assertEquals("22222222-2222-2222-2222-222222222222", creds.getSessionId())

        val latest = repo.observeLatest().first()
        assertEquals(118, latest?.value)
        assertEquals(Trend.Flat, latest?.trend)

        val lastTwoHours = repo.getHistory(hours = 2)
        assertEquals(1, lastTwoHours.size)
        assertEquals(118, lastTwoHours[0].value)

        val lastSixHours = repo.getHistory(hours = 6)
        assertEquals(2, lastSixHours.size)
    }

    @Test
    fun refresh_onSessionExpired_reauthenticatesOnceAndSucceeds() = runBlocking {
        val now = 1700010000000L
        val dao = FakeGlucoseDao()
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "expired-session-id"
        )
        var loginCalls = 0
        var readCalls = 0

        val client = shareClient { req ->
            when {
                req.url.encodedPath.endsWith(ShareConstants.LOGIN_BY_ID) -> {
                    loginCalls++
                    200 to "\"fresh-session-id\""
                }
                req.url.encodedPath.endsWith(ShareConstants.READ_GLUCOSE) -> {
                    readCalls++
                    if (req.url.queryParameter("sessionId") == "expired-session-id") {
                        500 to """{"Code":"SessionIdNotFound","Message":"Session expired"}"""
                    } else {
                        200 to """[{"WT":"Date($now)","ST":"Date($now)","DT":"Date($now-0500)","Value":95,"Trend":"SingleDown"}]"""
                    }
                }
                else -> 404 to ""
            }
        }
        val repo = GlucoseRepositoryImpl(client, dao, creds, nowMillis = { now })

        val result = repo.refresh()

        assertTrue(result.isSuccess)
        assertEquals(1, loginCalls)
        assertEquals(2, readCalls)
        assertEquals("fresh-session-id", creds.getSessionId())
        assertEquals(95, repo.observeLatest().first()?.value)
        assertEquals(Trend.Down, repo.observeLatest().first()?.trend)
    }

    @Test
    fun refresh_doesNotLoopWhenRetryAlsoExpires() = runBlocking {
        val dao = FakeGlucoseDao()
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "expired-session-id"
        )
        var readCalls = 0

        val client = shareClient { req ->
            when {
                req.url.encodedPath.endsWith(ShareConstants.LOGIN_BY_ID) ->
                    200 to "\"still-bad-session\""
                req.url.encodedPath.endsWith(ShareConstants.READ_GLUCOSE) -> {
                    readCalls++
                    401 to ""
                }
                else -> 404 to ""
            }
        }
        val repo = GlucoseRepositoryImpl(client, dao, creds)

        val result = repo.refresh()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.SessionExpiredException)
        assertEquals(2, readCalls)
        assertNull(creds.getSessionId())
    }

    @Test
    fun refresh_withoutCredentials_returnsAuthenticationFailure() = runBlocking {
        val repo = GlucoseRepositoryImpl(
            shareApiClient = shareClient { _ -> 200 to "[]" },
            glucoseDao = FakeGlucoseDao(),
            credentialStore = InMemoryDexcomCredentialStore()
        )

        val result = repo.refresh()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShareApiException.AuthenticationException)
    }
}
