package com.aiprocessingservice.integration

import com.aiprocessingservice.config.TestJwtConfig
import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.models.ProcessingEvent
import com.aiprocessingservice.repositories.ProcessingEventRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.BeforeEach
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
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=none",
    ]
)
@Import(TestJwtConfig::class)
class PipelineMonitoringControllerIntegrationTest {

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var repository: ProcessingEventRepository

    private val objectMapper = ObjectMapper()

    @BeforeEach
    fun cleanDb() {
        repository.deleteAll()
    }

    @Test
    fun `admin should get filtered processing events`() {
        val fileId = UUID.randomUUID()
        val fileVersionId = UUID.randomUUID()
        val ownerUserId = UUID.randomUUID()

        repository.save(
            ProcessingEvent(
                fileId = fileId,
                fileVersionId = fileVersionId,
                ownerUserId = ownerUserId,
                eventType = EventType.PROCESSING_COMPLETED,
                durationMs = 2500,
            )
        )
        repository.save(
            ProcessingEvent(
                fileId = UUID.randomUUID(),
                fileVersionId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                eventType = EventType.DOWNLOAD_FAILED,
                errorMessage = "download failed",
            )
        )

        val response = exchangeWithBearer(
            path = "/api/admin/monitoring/events?eventType=PROCESSING_COMPLETED&page=0&size=10",
            token = "admin-token"
        )

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(1, json.path("totalElements").asInt())
        assertEquals("PROCESSING_COMPLETED", json.path("content").first().path("eventType").asText())
        assertEquals(fileId.toString(), json.path("content").first().path("fileId").asText())
    }

    @Test
    fun `admin should get events for a specific file`() {
        val fileId = UUID.randomUUID()

        repository.save(
            ProcessingEvent(
                fileId = fileId,
                fileVersionId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                eventType = EventType.PROCESSING_STARTED,
            )
        )
        repository.save(
            ProcessingEvent(
                fileId = fileId,
                fileVersionId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                eventType = EventType.RETRY_ATTEMPTED,
                attemptNumber = 2,
                errorMessage = "llm timeout",
            )
        )

        val response = exchangeWithBearer(
            path = "/api/admin/monitoring/events/file/$fileId",
            token = "admin-token"
        )

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(2, json.size())
        assertEquals(fileId.toString(), json.first().path("fileId").asText())
    }

    @Test
    fun `admin should get aggregated pipeline stats`() {
        val sharedFileId = UUID.randomUUID()
        val ownerUserId = UUID.randomUUID()

        repository.save(
            ProcessingEvent(
                fileId = sharedFileId,
                fileVersionId = UUID.randomUUID(),
                ownerUserId = ownerUserId,
                eventType = EventType.PROCESSING_COMPLETED,
                durationMs = 1200,
            )
        )
        repository.save(
            ProcessingEvent(
                fileId = UUID.randomUUID(),
                fileVersionId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                eventType = EventType.DOWNLOAD_FAILED,
                errorMessage = "network error",
            )
        )
        repository.save(
            ProcessingEvent(
                fileId = sharedFileId,
                fileVersionId = UUID.randomUUID(),
                ownerUserId = ownerUserId,
                eventType = EventType.RETRY_ATTEMPTED,
                attemptNumber = 2,
                durationMs = 500,
                errorMessage = "llm error",
            )
        )

        val response = exchangeWithBearer(
            path = "/api/admin/monitoring/stats?since=24",
            token = "admin-token"
        )

        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body
        assertNotNull(body)

        val json = objectMapper.readTree(body)
        assertEquals(3, json.path("totalEvents").asInt())
        assertEquals(1, json.path("successfulCount").asInt())
        assertEquals(1, json.path("downloadFailedCount").asInt())
        assertEquals(1, json.path("retryAttemptedCount").asInt())
    }

    private fun exchangeWithBearer(path: String, token: String): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.setBearerAuth(token)

        return restTemplate.exchange<String>(
            "http://localhost:$port$path",
            HttpMethod.GET,
            HttpEntity<Void>(headers),
        )
    }
}
