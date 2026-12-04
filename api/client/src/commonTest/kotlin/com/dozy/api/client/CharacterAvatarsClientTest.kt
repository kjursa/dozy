package com.dozy.api.client

import com.dozy.api.client.characteravatar.v1.AvatarCatalogResult
import com.dozy.api.client.characteravatar.v1.AvatarStartResult
import com.dozy.api.client.characteravatar.v1.AvatarStatusResult
import com.dozy.api.contracts.v1.characteravatar.AvatarRequestDto
import com.dozy.api.contracts.v1.characteravatar.CatalogAvatarDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CharacterAvatarsClientTest {
    private val input = AvatarRequestDto("CHILD", "kind", "eyes")

    private fun sdk(http: HttpClient) = DozyClient(http, DozyClientConfig("https://example.test")).characterAvatars.v1

    @Test fun readsCatalogAndClassifiesServerFailures() =
        runTest {
            val http =
                HttpClient(
                    MockEngine { request ->
                        assertEquals("GET", request.method.value)
                        assertEquals("/api/v1/character-avatars", request.url.encodedPath)
                        respond("""{"avatars":[{"id":"boy","url":"https://example.test/boy.png","category":"PERSON","name":"Boy"}]}""")
                    },
                )
            http.use {
                val result = assertIs<AvatarCatalogResult.Success>(sdk(http).catalog())
                assertEquals(listOf(CatalogAvatarDto("boy", "https://example.test/boy.png", "PERSON", "Boy")), result.response.avatars)
            }

            HttpClient(MockEngine { respond("unavailable", HttpStatusCode.ServiceUnavailable) }).use {
                assertEquals(AvatarCatalogResult.TechnicalError(TechnicalError.Server(503)), sdk(it).catalog())
            }
        }

    @Test fun eachMethodSendsOneRequestAndFailedJobIsSuccess() =
        runTest {
            var requests = 0
            val http =
                HttpClient(
                    MockEngine { request ->
                        requests++

                        when (requests) {
                            1 -> {
                                assertEquals("POST", request.method.value)
                                assertEquals("/api/v1/character-avatars", request.url.encodedPath)
                                val body = (request.body as TextContent).text
                                assertEquals(input, Json.decodeFromString<AvatarRequestDto>(body))
                                assertEquals(setOf("type", "personality", "appearance"), Json.parseToJsonElement(body).jsonObject.keys)
                                respond("""{"jobId":"job","status":"QUEUED"}""", HttpStatusCode.Accepted)
                            }
                            else -> {
                                assertEquals("GET", request.method.value)
                                assertEquals("/api/v1/character-avatars/job", request.url.encodedPath)
                                respond("""{"jobId":"job","status":"FAILED","error":"GENERATION_FAILED"}""")
                            }
                        }
                    },
                )
            try {
                assertEquals("QUEUED", (sdk(http).start(input) as AvatarStartResult.Success).response.status)
                assertEquals(1, requests)
                assertEquals("GENERATION_FAILED", (sdk(http).status("job") as AvatarStatusResult.Success).response.error)
                assertEquals(2, requests)
            } finally {
                http.close()
            }
        }

    @Test fun malformedTerminalCombinationsAreCommunicationFailures() =
        runTest {
            for (body in listOf(
                "{}",
                "not json",
                """{"jobId":"job","status":"READY"}""",
                """{"jobId":"job","status":"FAILED"}""",
                """{"jobId":"job","status":"RUNNING","error":"GENERATION_FAILED"}""",
                """{"jobId":"other","status":"QUEUED"}""",
            )) {
                val http = HttpClient(MockEngine { respond(body) })
                try {
                    assertIs<TechnicalError.Communication>(assertIs<AvatarStatusResult.TechnicalError>(sdk(http).status("job")).error)
                } finally {
                    http.close()
                }
            }
        }
}
