package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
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
import java.io.IOException
import java.net.SocketTimeoutException

class GlucoseRepositoryImplTest {

    private class FakeGlucoseDao : GlucoseDao {
        private val store = MutableStateFlow<Map<Pair<String, Long>, GlucoseReadingEntity>>(emptyMap())
        private val subjects = MutableStateFlow<Map<String, GlucoseSubjectEntity>>(emptyMap())

        override suspend fun insert(reading: GlucoseReadingEntity) {
            store.value = store.value + ((reading.subjectId to reading.timestamp) to reading)
        }

        override suspend fun insertAll(readings: List<GlucoseReadingEntity>) {
            store.value = store.value + readings.associateBy { it.subjectId to it.timestamp }
        }

        override fun getLatest(): Flow<GlucoseReadingEntity?> =
            store.map { map -> map.values.maxByOrNull { it.timestamp } }

        override fun getLatestForSubject(subjectId: String): Flow<GlucoseReadingEntity?> =
            store.map { map ->
                map.values.filter { it.subjectId == subjectId }.maxByOrNull { it.timestamp }
            }

        override fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            store.map { map ->
                map.values
                    .filter { it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override fun getSinceForSubject(subjectId: String, timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            store.map { map ->
                map.values
                    .filter { it.subjectId == subjectId && it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override suspend fun deleteOlderThan(timestamp: Long) {
            store.value = store.value.filterKeys { it.second >= timestamp }
        }

        override suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long) {
            store.value = store.value.filterKeys { (subj, ts) -> subj != subjectId || ts >= timestamp }
        }

        override suspend fun getAllReadings(): List<GlucoseReadingEntity> =
            store.value.values.sortedWith(compareBy<GlucoseReadingEntity> { it.subjectId }.thenByDescending { it.timestamp })

        override suspend fun clearAllReadings() {
            store.value = emptyMap()
        }

        override suspend fun upsertSubject(subject: GlucoseSubjectEntity) {
            subjects.value = subjects.value + (subject.id to subject)
        }

        override suspend fun upsertSubjects(subjects: List<GlucoseSubjectEntity>) {
            this.subjects.value = this.subjects.value + subjects.associateBy { it.id }
        }

        override fun observeSubjects(): Flow<List<GlucoseSubjectEntity>> =
            subjects.map { map ->
                map.values.sortedWith(
                    compareBy<GlucoseSubjectEntity> { if (it.type == "SELF") 0 else 1 }
                        .thenBy { it.displayName }
                )
            }

        override suspend fun getAllSubjects(): List<GlucoseSubjectEntity> =
            subjects.value.values.sortedWith(
                compareBy<GlucoseSubjectEntity> { if (it.type == "SELF") 0 else 1 }
                    .thenBy { it.displayName }
            )

        override suspend fun clearAllSubjects() {
            subjects.value = emptyMap()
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

    private fun shareClient(
        retryBackoffMillis: List<Long> = listOf(10L, 20L),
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
        return ShareApiClient(
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            baseUrl = ShareConstants.US_BASE_URL,
            retryBackoffMillis = retryBackoffMillis,
            delayMillis = {}
        )
    }

    @Test
    fun refresh_establishesSession_persistsReadings_tracksPollTimestamp_andServesHistory() = runBlocking {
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
        assertNull(repo.lastSuccessfulPoll.value)

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NewData)
        val newData = result as GlucoseRefreshResult.NewData
        assertEquals(118, newData.latestReading.value)
        assertEquals(2, newData.newReadingCount)
        assertEquals(now, newData.polledAtMillis)
        assertEquals(now, repo.lastSuccessfulPoll.value)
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
    fun refresh_distinguishesNewDataFromNoNewData_andTracksLastSuccessfulPoll() = runBlocking {
        var now = 1700010000000L
        val dao = FakeGlucoseDao()
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "22222222-2222-2222-2222-222222222222"
        )
        var payload = """
            [{"WT":"Date(1700009940000)","ST":"Date(1700009940000)","DT":"Date(1700009940000-0500)","Value":115,"Trend":"Flat"}]
        """.trimIndent()

        val client = shareClient { _ -> 200 to payload }
        val repo = GlucoseRepositoryImpl(client, dao, creds, nowMillis = { now })

        // 1. Initial reading -> NewData
        val first = repo.refresh()
        assertTrue(first is GlucoseRefreshResult.NewData)
        assertEquals(now, repo.lastSuccessfulPoll.value)

        // 2. Same reading returned again -> NoNewData (still updates lastSuccessfulPoll)
        now += 90_000L
        val second = repo.refresh()
        assertTrue(second is GlucoseRefreshResult.NoNewData)
        assertEquals(now, (second as GlucoseRefreshResult.NoNewData).polledAtMillis)
        assertEquals(now, repo.lastSuccessfulPoll.value)

        // 3. Empty reading list -> NoNewData (still updates lastSuccessfulPoll)
        now += 90_000L
        payload = "[]"
        val third = repo.refresh()
        assertTrue(third is GlucoseRefreshResult.NoNewData)
        assertEquals(now, repo.lastSuccessfulPoll.value)

        // 4. Newer reading arrives -> NewData with count = 1
        now += 120_000L
        payload = """
            [
              {"WT":"Date(1700010240000)","ST":"Date(1700010240000)","DT":"Date(1700010240000-0500)","Value":122,"Trend":"FortyFiveUp"},
              {"WT":"Date(1700009940000)","ST":"Date(1700009940000)","DT":"Date(1700009940000-0500)","Value":115,"Trend":"Flat"}
            ]
        """.trimIndent()
        val fourth = repo.refresh()
        assertTrue(fourth is GlucoseRefreshResult.NewData)
        val newData = fourth as GlucoseRefreshResult.NewData
        assertEquals(122, newData.latestReading.value)
        assertEquals(1, newData.newReadingCount)
        assertEquals(now, repo.lastSuccessfulPoll.value)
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

        assertTrue(result is GlucoseRefreshResult.NewData)
        assertEquals(1, loginCalls)
        assertEquals(2, readCalls)
        assertEquals("fresh-session-id", creds.getSessionId())
        assertEquals(now, repo.lastSuccessfulPoll.value)
        assertEquals(95, repo.observeLatest().first()?.value)
        assertEquals(Trend.Down, repo.observeLatest().first()?.trend)
    }

    @Test
    fun refresh_onHttp401_reauthenticatesOnceAndSucceeds() = runBlocking {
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
                        401 to ""
                    } else {
                        200 to "[]"
                    }
                }
                else -> 404 to ""
            }
        }
        val repo = GlucoseRepositoryImpl(client, dao, creds, nowMillis = { now })

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NoNewData)
        assertEquals(1, loginCalls)
        assertEquals(2, readCalls)
        assertEquals(now, repo.lastSuccessfulPoll.value)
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

        assertTrue(result is GlucoseRefreshResult.RequestFailed)
        val failure = result as GlucoseRefreshResult.RequestFailed
        assertEquals(GlucoseRefreshFailureReason.SESSION_EXPIRED, failure.reason)
        assertEquals(2, readCalls)
        assertNull(creds.getSessionId())
        assertNull(repo.lastSuccessfulPoll.value)
    }

    @Test
    fun refresh_onNetworkTimeout_returnsTimeoutFailureWithoutUpdatingLastSuccessfulPoll() = runBlocking {
        var now = 1700010000000L
        val dao = FakeGlucoseDao()
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "22222222-2222-2222-2222-222222222222"
        )
        var shouldTimeout = false
        val client = shareClient(retryBackoffMillis = listOf(10L, 20L)) { _ ->
            if (shouldTimeout) {
                throw SocketTimeoutException("Read timed out")
            }
            200 to """[{"WT":"Date($now)","ST":"Date($now)","DT":"Date($now-0500)","Value":110,"Trend":"Flat"}]"""
        }
        val repo = GlucoseRepositoryImpl(client, dao, creds, nowMillis = { now })

        // First poll succeeds and sets lastSuccessfulPoll
        assertTrue(repo.refresh() is GlucoseRefreshResult.NewData)
        val firstPollTime = now
        assertEquals(firstPollTime, repo.lastSuccessfulPoll.value)

        // Second poll times out -> RequestFailed(NETWORK_TIMEOUT), lastSuccessfulPoll unchanged
        now += 90_000L
        shouldTimeout = true
        val failed = repo.refresh()

        assertTrue(failed is GlucoseRefreshResult.RequestFailed)
        val requestFailed = failed as GlucoseRefreshResult.RequestFailed
        assertEquals(GlucoseRefreshFailureReason.NETWORK_TIMEOUT, requestFailed.reason)
        assertEquals(firstPollTime, repo.lastSuccessfulPoll.value)
    }

    @Test
    fun refresh_onIOException_returnsNetworkErrorWithoutCrashing() = runBlocking {
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "22222222-2222-2222-2222-222222222222"
        )
        val client = shareClient(retryBackoffMillis = listOf(10L)) { _ ->
            throw IOException("Network unreachable")
        }
        val repo = GlucoseRepositoryImpl(client, FakeGlucoseDao(), creds)

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.RequestFailed)
        val failed = result as GlucoseRefreshResult.RequestFailed
        assertEquals(GlucoseRefreshFailureReason.NETWORK_ERROR, failed.reason)
        assertNull(repo.lastSuccessfulPoll.value)
    }

    @Test
    fun refresh_onTransientIOExceptionThenSuccess_retriesAndUpdatesLastSuccessfulPoll() = runBlocking {
        val now = 1700010000000L
        val creds = InMemoryDexcomCredentialStore(
            initialUsername = "parent@example.com",
            initialPassword = "secret",
            initialAccountId = "11111111-1111-1111-1111-111111111111",
            initialSessionId = "22222222-2222-2222-2222-222222222222"
        )
        var attempts = 0
        val client = shareClient(retryBackoffMillis = listOf(10L, 20L)) { _ ->
            attempts++
            if (attempts == 1) {
                throw IOException("Temporary socket reset")
            }
            200 to """[{"WT":"Date($now)","ST":"Date($now)","DT":"Date($now-0500)","Value":130,"Trend":"Flat"}]"""
        }
        val repo = GlucoseRepositoryImpl(client, FakeGlucoseDao(), creds, nowMillis = { now })

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NewData)
        assertEquals(2, attempts)
        assertEquals(now, repo.lastSuccessfulPoll.value)
    }

    @Test
    fun refresh_withoutCredentials_returnsAuthenticationFailure() = runBlocking {
        val repo = GlucoseRepositoryImpl(
            shareApiClient = shareClient { _ -> 200 to "[]" },
            glucoseDao = FakeGlucoseDao(),
            credentialStore = InMemoryDexcomCredentialStore()
        )

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.RequestFailed)
        val failed = result as GlucoseRefreshResult.RequestFailed
        assertEquals(GlucoseRefreshFailureReason.AUTHENTICATION_FAILED, failed.reason)
        assertNull(repo.lastSuccessfulPoll.value)
    }
}
