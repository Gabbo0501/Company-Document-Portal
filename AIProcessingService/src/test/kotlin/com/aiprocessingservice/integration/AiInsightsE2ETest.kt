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

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.kafka.listener.auto-startup=false",
    ]
)
@Import(TestJwtConfig::class)
class AiInsightsE2ETest {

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
    fun `e2e should return paginated and sorted ai insights`() {
        val tracesPage1 = (1..10).joinToString(",") {
            "{\"id\":\"trace-$it\",\"timestamp\":\"2026-03-27T09:${"%02d".format(it)}:00Z\",\"metadata\":{\"filename\":\"f-$it\",\"model\":\"llama\"}}"
        }
        enqueueLangfuseJson("{\"data\":[$tracesPage1],\"meta\":{\"page\":1,\"totalPages\":2}}")
        enqueueLangfuseJson(
            """
            {
              "data": [
                {"id": "trace-11", "timestamp": "2026-03-27T10:01:00Z", "metadata": {"filename": "f-11", "model": "llama"}},
                {"id": "trace-12", "timestamp": "2026-03-27T10:02:00Z", "metadata": {"filename": "f-12", "model": "gpt"}}
              ],
              "meta": {"page": 2, "totalPages": 2}
            }
            """.trimIndent()
        )

        val observationsPage1 = (1..10).joinToString(",") {
            "{\"traceId\":\"trace-$it\",\"usage\":{\"total\":10}}"
        }
        enqueueLangfuseJson("{\"data\":[$observationsPage1],\"meta\":{\"page\":1,\"totalPages\":2}}")
        enqueueLangfuseJson(
            """
            {
              "data": [
                {"traceId": "trace-11", "usage": {"total": 10}},
                {"traceId": "trace-12", "usage": {"total": 10}}
              ],
              "meta": {"page": 2, "totalPages": 2}
            }
            """.trimIndent()
        )
        // Scores endpoint is requested when traces don't embed scores.
        enqueueLangfuseJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val response = callSummary()

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(12, json.path("totalProcessedFiles").asInt())
        assertEquals(120L, json.path("totalTokensUsed").asLong())
        assertEquals(10, json.path("fileProcessingRecentActivity").size())
        assertEquals("trace-12", json.path("fileProcessingRecentActivity").first().path("traceId").asText())
        assertEquals(11, json.path("fileProcessingModelDistribution").path("llama").asInt())
        assertEquals(1, json.path("fileProcessingModelDistribution").path("gpt").asInt())
    }

    @Test
    fun `e2e should keep traces and return zero tokens when observations call fails`() {
        enqueueLangfuseJson(
            """
            {
              "data": [
                {"id": "trace-1", "timestamp": "2026-03-27T10:00:00Z", "metadata": {"filename": "doc", "model": "llama"}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueLangfuseJson("{\"error\":\"internal\"}", 500)
        // Scores endpoint still gets called even if observations fail.
        enqueueLangfuseJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val response = callSummary()

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(1, json.path("totalProcessedFiles").asInt())
        assertEquals(0L, json.path("totalTokensUsed").asLong())
        assertEquals(0.0, json.path("estimatedCostUsd").asDouble())
    }

    private fun callSummary(): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.setBearerAuth("admin-token")

        return restTemplate.exchange<String>(
            "http://localhost:$port/api/admin/ai-insights/summary",
            HttpMethod.GET,
            HttpEntity<Void>(headers),
        )
    }

    private fun enqueueLangfuseJson(body: String, statusCode: Int = 200) {
        langfuseMockServer.enqueue(
            MockResponse()
                .setResponseCode(statusCode)
                .setHeader("Content-Type", "application/json")
                .setBody(body),
        )
    }
}
