package com.aiprocessingservice.integration

import com.aiprocessingservice.config.TestJwtConfig
import com.fasterxml.jackson.databind.ObjectMapper
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.test.web.client.exchange
import org.springframework.boot.test.web.client.getForEntity
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import java.time.Instant
import java.time.temporal.ChronoUnit

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.kafka.listener.auto-startup=false",
    ]
)
@Import(TestJwtConfig::class)
class AiInsightsControllerIntegrationTest {

    companion object {
        private val langfuseMockServer: MockWebServer = MockWebServer().apply { start() }

        @JvmStatic
        @DynamicPropertySource
        fun registerDynamicProperties(registry: DynamicPropertyRegistry) {
            registry.add("langfuse.base-url") { langfuseMockServer.url("/").toString().removeSuffix("/") }
            registry.add("langfuse.public-key") { "pk-test" }
            registry.add("langfuse.secret-key") { "sk-test" }
        }

        @JvmStatic
        @AfterAll
        fun stopMockServer() {
            langfuseMockServer.shutdown()
        }
    }

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    private val objectMapper = ObjectMapper()

    @Test
    fun `should reject summary endpoint without bearer token`() {
        val response = restTemplate.getForEntity<String>(endpoint("/api/admin/ai-insights/summary"))

        assertEquals(HttpStatus.UNAUTHORIZED, response.statusCode)
    }

    @Test
    fun `should return ai insights summary when authenticated`() {
        enqueueLangfuseJson(
            """
            {
              "data": [
                {
                  "id": "trace-1",
                  "timestamp": "2026-03-27T10:00:00Z",
                  "metadata": {"filename": "doc-1.pdf", "status": "COMPLETED", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 1.0}]
                },
                {
                  "id": "trace-2",
                  "timestamp": "2026-03-27T09:00:00Z",
                  "metadata": {"filename": "doc-2.pdf", "status": "COMPLETED", "model": "gpt-4o-mini"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 0.0}]
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueLangfuseJson(
            """
            {
              "data": [
                {"traceId": "trace-1", "usage": {"total": 40}},
                {"traceId": "trace-2", "usage": {"input": 30, "output": 10}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        val headers = HttpHeaders()
        headers.setBearerAuth("admin-token")

        val response: ResponseEntity<String> = restTemplate.exchange<String>(
            endpoint("/api/admin/ai-insights/summary"),
            HttpMethod.GET,
            HttpEntity<Void>(headers),
        )

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(2, json.path("totalProcessedFiles").asInt())
        assertEquals(0.5, json.path("averageUserRating").asDouble())
        assertEquals(80L, json.path("totalTokensUsed").asLong())
        assertEquals(2, json.path("fileProcessingRecentActivity").size())

        val tracesRequest = langfuseMockServer.takeRequest()
        assertTrue(tracesRequest.path!!.contains("/api/public/traces"))
        assertTrue(tracesRequest.getHeader("Authorization")!!.startsWith("Basic "))

        val observationsRequest = langfuseMockServer.takeRequest()
        assertTrue(observationsRequest.path!!.contains("/api/public/observations"))
    }

    @Test
    fun `should apply since filter on summary endpoint`() {
        val oldTimestamp = Instant.now().minus(2, ChronoUnit.HOURS).toString()
        val newTimestamp = Instant.now().minus(30, ChronoUnit.MINUTES).toString()

        enqueueLangfuseJson(
            """
            {
              "data": [
                {
                  "id": "trace-old",
                  "timestamp": "$oldTimestamp",
                  "metadata": {"filename": "doc-old.pdf", "status": "COMPLETED", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 0.0}]
                },
                {
                  "id": "trace-new",
                  "timestamp": "$newTimestamp",
                  "metadata": {"filename": "doc-new.pdf", "status": "COMPLETED", "model": "gpt-4o-mini"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 1.0}]
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueLangfuseJson(
            """
            {
              "data": [
                {"traceId": "trace-old", "usage": {"total": 40}},
                {"traceId": "trace-new", "usage": {"total": 60}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        val headers = HttpHeaders()
        headers.setBearerAuth("admin-token")

        val response: ResponseEntity<String> = restTemplate.exchange<String>(
            endpoint("/api/admin/ai-insights/summary?since=1"),
            HttpMethod.GET,
            HttpEntity<Void>(headers),
        )

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(1, json.path("totalProcessedFiles").asInt())
        assertEquals(60L, json.path("totalTokensUsed").asLong())
        assertEquals("trace-new", json.path("fileProcessingRecentActivity").first().path("traceId").asText())
    }

    private fun endpoint(path: String): String = "http://localhost:$port$path"

    private fun enqueueLangfuseJson(body: String, statusCode: Int = 200) {
        langfuseMockServer.enqueue(
            MockResponse()
                .setResponseCode(statusCode)
                .setHeader("Content-Type", "application/json")
                .setBody(body),
        )
    }
}
