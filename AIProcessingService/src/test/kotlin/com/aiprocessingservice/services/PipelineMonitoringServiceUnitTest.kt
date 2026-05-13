package com.aiprocessingservice.services

import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.models.ProcessingEvent
import com.aiprocessingservice.repositories.ProcessingEventRepository
import io.micrometer.tracing.Tracer
import io.mockk.clearAllMocks
import io.mockk.CapturingSlot
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.ResponseEntity
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PipelineMonitoringServiceUnitTest {

    private lateinit var repository: ProcessingEventRepository
    private lateinit var tracer: Tracer
    private lateinit var webClient: WebClient
    private lateinit var requestBodyUriSpec: WebClient.RequestBodyUriSpec
    private lateinit var requestBodySpec: WebClient.RequestBodySpec
    private lateinit var requestHeadersSpec: WebClient.RequestHeadersSpec<*>
    private lateinit var responseSpec: WebClient.ResponseSpec
    private lateinit var service: PipelineMonitoringService

    @BeforeEach
    fun setup() {
        repository = mockk()
        tracer = mockk(relaxed = true)
        webClient = mockk()
        requestBodyUriSpec = mockk()
        requestBodySpec = mockk()
        requestHeadersSpec = mockk()
        responseSpec = mockk()

        service = PipelineMonitoringService(
            repository = repository,
            tracer = tracer,
            webClient = webClient,
            fileServiceBaseUrl = "http://fileservice",
        )
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `recordEvent should save event and forward timeline payload`() {
        val fileId = UUID.randomUUID()
        val fileVersionId = UUID.randomUUID()
        val ownerUserId = UUID.randomUUID()
        val savedSlot = slot<ProcessingEvent>()
        val payloadSlot = slot<Map<String, String?>>()

        every { repository.save(capture(savedSlot)) } answers {
            savedSlot.captured.apply { id = UUID.randomUUID() }
        }
        setupForwarding(payloadSlot)

        val saved = service.recordEvent(
            fileId = fileId,
            fileVersionId = fileVersionId,
            ownerUserId = ownerUserId,
            eventType = EventType.RETRY_ATTEMPTED,
            traceId = "trace-123",
            attemptNumber = 2,
            durationMs = 450,
            errorMessage = "temporary failure",
            errorDetails = "stack",
        )

        assertNotNull(saved.id)
        assertEquals(fileId, saved.fileId)
        assertEquals("trace-123", saved.traceId)
        assertEquals(EventType.RETRY_ATTEMPTED.name, payloadSlot.captured["eventType"])
        assertEquals("Error: temporary failure. Attempt: 2. Duration: 450ms.", payloadSlot.captured["message"])

        verify { requestBodyUriSpec.uri("http://fileservice/api/internal/files/$fileId/events") }
        verify { responseSpec.toBodilessEntity() }
    }

    @Test
    fun `recordEvent should still return saved event when timeline forwarding throws`() {
        val savedEvent = ProcessingEvent(
            id = UUID.randomUUID(),
            fileId = UUID.randomUUID(),
            fileVersionId = UUID.randomUUID(),
            ownerUserId = UUID.randomUUID(),
            eventType = EventType.PROCESSING_COMPLETED,
        )

        every { repository.save(any()) } returns savedEvent
        every { webClient.post() } throws IllegalStateException("FileService unavailable")

        val result = service.recordEvent(
            fileId = savedEvent.fileId,
            fileVersionId = savedEvent.fileVersionId,
            ownerUserId = savedEvent.ownerUserId,
            eventType = EventType.PROCESSING_COMPLETED,
            traceId = "trace-ok",
        )

        assertEquals(savedEvent, result)
    }

    @Test
    fun `getStats should aggregate counts and success rates`() {
        val since = Instant.parse("2026-05-10T00:00:00Z")
        every { repository.countByEventTypeSince(since) } returns listOf(
            arrayOf(EventType.PROCESSING_COMPLETED, 4L),
            arrayOf(EventType.RETRY_EXHAUSTED, 1L),
            arrayOf(EventType.UNSUPPORTED_TYPE, 2L),
            arrayOf(EventType.DOWNLOAD_FAILED, 1L),
            arrayOf(EventType.RETRY_ATTEMPTED, 3L),
            arrayOf(EventType.PROCESSING_STARTED, 5L),
        )
        every {
            repository.avgProcessingDurationByEventType(EventType.PROCESSING_COMPLETED, since)
        } returns 1250.0

        val stats = service.getStats(since)

        assertEquals(16, stats.totalEvents)
        assertEquals(4, stats.successfulCount)
        assertEquals(4, stats.totalFailedCount)
        assertEquals(1, stats.aiProcessingFailedCount)
        assertEquals(2, stats.unsupportedTypeCount)
        assertEquals(1, stats.downloadFailedCount)
        assertEquals(3, stats.retryAttemptedCount)
        assertEquals(1250.0, stats.avgProcessingTimeMs)
        assertEquals(50.0, stats.successRate)
        assertEquals(80.0, stats.aiSuccessRate)
        assertEquals(since, stats.periodStart)
    }

    @Test
    fun `getStats should return zero rates when there are no terminal events`() {
        val since = Instant.parse("2026-05-10T00:00:00Z")
        every { repository.countByEventTypeSince(since) } returns emptyList()
        every {
            repository.avgProcessingDurationByEventType(EventType.PROCESSING_COMPLETED, since)
        } returns null

        val stats = service.getStats(since)

        assertEquals(0, stats.totalEvents)
        assertEquals(0.0, stats.successRate)
        assertEquals(0.0, stats.aiSuccessRate)
        assertEquals(null, stats.avgProcessingTimeMs)
    }

    private fun setupForwarding(payloadSlot: CapturingSlot<Map<String, String?>>) {
        every { webClient.post() } returns requestBodyUriSpec
        every { requestBodyUriSpec.uri(any<String>()) } returns requestBodySpec
        every { requestBodySpec.bodyValue(capture(payloadSlot)) } returns requestHeadersSpec
        every { requestHeadersSpec.retrieve() } returns responseSpec
        every { responseSpec.toBodilessEntity() } returns Mono.just(ResponseEntity.ok().build())
    }
}
