package com.nextv.data.iptv

import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.network.NexTVHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class XtreamApiClientTest {

    @Test
    fun urlHelpers_normalizeServerAndBuildTsHlsAndXmltvUrls() {
        val client = createClient { error("Unused network call") }

        assertEquals(
            "http://portal.example.invalid:8080",
            client.normalizeServerUrl("  portal.example.invalid:8080/player_api.php/  "),
        )
        assertEquals(
            "https://portal.example.invalid",
            client.normalizeServerUrl("https://portal.example.invalid///"),
        )
        assertEquals(
            "http://portal.example.invalid:8080/live/alice/s3cr3t/1042.ts",
            client.buildLiveStreamUrl(
                serverUrl = "portal.example.invalid:8080/",
                username = "alice",
                password = "s3cr3t",
                streamId = "1042",
                format = LiveStreamFormat.TS,
            ),
        )
        assertEquals(
            "https://portal.example.invalid/live/alice/s3cr3t/1042.m3u8",
            client.buildLiveStreamUrl(
                serverUrl = "https://portal.example.invalid/",
                username = "alice",
                password = "s3cr3t",
                streamId = "1042",
                format = LiveStreamFormat.HLS,
            ),
        )
        assertEquals(
            "https://portal.example.invalid/xmltv.php?username=alice&password=p%40ss",
            client.buildDefaultXmltvUrl(
                serverUrl = "https://portal.example.invalid/",
                username = "alice",
                password = "p@ss",
            ),
        )
    }

    @Test
    fun apiMethods_handleMessyJsonTypesNullsAndEmptyArraysWithoutCrashing() = runTest {
        val client = createClient { request ->
            val action = request.url.parameters["action"]
            val body = when (action) {
                null -> """
                    {
                      "user_info": {
                        "status": "Active",
                        "auth": "1",
                        "exp_date": "1893456000",
                        "active_cons": 0,
                        "max_connections": "2"
                      },
                      "server_info": {
                        "url": "portal.example.invalid",
                        "port": 8080,
                        "https_port": null,
                        "server_protocol": "http"
                      }
                    }
                """.trimIndent()

                "get_live_categories" -> """
                    [
                      {"category_id": 10, "category_name": "News", "parent_id": "0"},
                      {"category_id": "20", "category_name": "Sports", "parent_id": null},
                      {"category_id": null, "category_name": "Broken"}
                    ]
                """.trimIndent()

                "get_live_streams" -> """
                    [
                      {
                        "num": "101",
                        "name": "World News HD",
                        "stream_type": "live",
                        "stream_id": 5001,
                        "stream_icon": null,
                        "epg_channel_id": "news.world",
                        "category_id": 10
                      },
                      {
                        "num": null,
                        "name": "Arena Sports 4K",
                        "stream_type": "live",
                        "stream_id": "5002",
                        "stream_icon": "https://cdn.example.invalid/arena.png",
                        "epg_channel_id": "",
                        "category_id": "20"
                      }
                    ]
                """.trimIndent()

                else -> "[]"
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
            )
        }

        val account = client.getAccountInfo("http://portal.example.invalid", "u", "p")
        assertTrue(account.isAuthenticated)
        assertEquals("Active", account.userInfo?.status)
        assertEquals(1893456000L, account.userInfo?.expDate)
        assertEquals(2, account.userInfo?.maxConnections)
        assertEquals("8080", account.serverInfo?.port)

        val categories = client.getLiveCategories("http://portal.example.invalid", "u", "p")
        assertEquals(2, categories.size)
        assertEquals("10", categories[0].categoryId)
        assertEquals("News", categories[0].categoryName)
        assertEquals("20", categories[1].categoryId)

        val streams = client.getLiveStreams("http://portal.example.invalid", "u", "p")
        assertEquals(2, streams.size)
        assertEquals("5001", streams[0].streamId)
        assertEquals(101, streams[0].num)
        assertNull(streams[0].streamIcon)
        assertEquals("10", streams[0].categoryId)
        assertEquals("5002", streams[1].streamId)
        assertNull(streams[1].epgChannelId)
    }

    @Test
    fun getShortEpg_decodesBase64AndFallsBackGracefullyOnPlainText() = runTest {
        val encodedTitle = Base64.getEncoder().encodeToString("Evening Bulletin Café".toByteArray(Charsets.UTF_8))
        val encodedDesc = Base64.getEncoder().encodeToString("Live headlines and weather.".toByteArray(Charsets.UTF_8))

        val client = createClient { _ ->
            respond(
                content = """
                    {
                      "epg_listings": [
                        {
                          "id": "1",
                          "epg_id": "news.world",
                          "title": "$encodedTitle",
                          "description": "$encodedDesc",
                          "start_timestamp": "1766000000",
                          "stop_timestamp": 1766003600
                        },
                        {
                          "id": 2,
                          "epg_id": "news.world",
                          "title": "Late Night Plain Title",
                          "description": "Plain text summary with spaces",
                          "start_timestamp": 1766003600,
                          "stop_timestamp": 1766007200
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val entries = client.getShortEpg("http://portal.example.invalid", "u", "p", streamId = "5001")
        assertEquals(2, entries.size)
        assertEquals("Evening Bulletin Café", entries[0].title)
        assertEquals("Live headlines and weather.", entries[0].description)
        assertEquals(1766000000L, entries[0].startTimestamp)
        assertEquals("Late Night Plain Title", entries[1].title)
        assertEquals("Plain text summary with spaces", entries[1].description)
        assertFalse(entries[0].title.isBlank())
    }

    private fun createClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): XtreamApiClient {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return XtreamApiClient(httpClient = httpClient, json = json)
    }
}
