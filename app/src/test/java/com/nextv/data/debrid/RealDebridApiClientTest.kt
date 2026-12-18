package com.nextv.data.debrid

import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.core.network.RateLimiter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealDebridApiClientTest {

    @Test
    fun getUser_parsesPremiumAccountAndExpiration() = runTest {
        val client = createApiClient { request ->
            assertEquals("Bearer test_rd_token", request.headers[HttpHeaders.Authorization])
            assertEquals("/rest/1.0/user", request.url.encodedPath)
            respondJson(
                """
                {
                  "id": 42,
                  "username": "nextv_tester",
                  "type": "premium",
                  "premium": 864000,
                  "expiration": "2027-12-31T23:59:59.000Z"
                }
                """.trimIndent(),
            )
        }

        val user = client.getUser("test_rd_token")
        assertTrue(user.isPremium)
        assertEquals("nextv_tester", user.username)
        assertEquals(864000L, user.premium)
        assertEquals(1830297599000L, user.expirationEpochMillis())
    }

    @Test
    fun rateLimiter_throttlesWhenWindowLimitReached() = runTest {
        var fakeClockMillis = 1_000L
        val recordedDelays = mutableListOf<Long>()
        val limiter = RateLimiter(
            maxRequests = 3,
            windowMillis = 60_000L,
            nowProvider = { fakeClockMillis },
            delayFn = { waitMs ->
                recordedDelays.add(waitMs)
                fakeClockMillis += waitMs
            },
        )

        repeat(3) {
            fakeClockMillis += 100L
            limiter.acquire()
        }
        assertTrue(recordedDelays.isEmpty())

        // 4th request exceeds 3 req/min window (first timestamp was 1_100L, expires at 61_100L).
        limiter.acquire()
        assertEquals(listOf(61_100L - 1_300L), recordedDelays)
        assertEquals(61_100L, fakeClockMillis)
    }

    @Test
    fun getTorrents_usesETagAndReusesCachedBodyOn304() = runTest {
        var calls = 0
        var seenIfNoneMatch: String? = null
        val client = createApiClient { request ->
            calls++
            if (calls == 1) {
                respond(
                    content = """[{"id":"TOR1","filename":"Sample.mkv","status":"downloaded"}]""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.ETag to listOf("\"rd-etag-v1\""),
                    ),
                )
            } else {
                seenIfNoneMatch = request.headers[HttpHeaders.IfNoneMatch]
                respond(content = "", status = HttpStatusCode.NotModified)
            }
        }

        val first = client.getTorrents("tok", limit = 25, bypassCache = false)
        val second = client.getTorrents("tok", limit = 25, bypassCache = false)

        assertEquals(2, calls)
        assertEquals("\"rd-etag-v1\"", seenIfNoneMatch)
        assertEquals(first, second)
        assertEquals("TOR1", second.single().id)
    }

    @Test
    fun errorPayloads_mapToTypedRealDebridErrors() = runTest {
        val scenarios = listOf(
            Triple(HttpStatusCode.Unauthorized, """{"error":"bad_token","error_code":8}""", RealDebridError.Unauthorized::class.java),
            Triple(HttpStatusCode.TooManyRequests, """{"error":"too_many_requests","error_code":34}""", RealDebridError.RateLimited::class.java),
            Triple(HttpStatusCode(451, "Unavailable For Legal Reasons"), """{"error":"infringing_file","error_code":35}""", RealDebridError.InfringingOrBlocked::class.java),
            Triple(HttpStatusCode.ServiceUnavailable, """{"error":"service_unavailable","error_code":25}""", RealDebridError.ServiceUnavailable::class.java),
        )

        for ((status, body, expectedClass) in scenarios) {
            val client = createApiClient {
                respond(
                    content = body,
                    status = status,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
            val caught = try {
                client.getUser("tok")
                null
            } catch (e: Throwable) {
                e
            }
            assertTrue("Expected ${expectedClass.simpleName} but got $caught", expectedClass.isInstance(caught))
        }
    }

    private fun createApiClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): RealDebridApiClient {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return RealDebridApiClient(
            baseUrl = "https://mock-rd.example.invalid/rest/1.0/",
            httpClient = httpClient,
            json = json,
            rateLimiter = RateLimiter(maxRequests = 220),
            etagCache = ETagCache(),
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
}
