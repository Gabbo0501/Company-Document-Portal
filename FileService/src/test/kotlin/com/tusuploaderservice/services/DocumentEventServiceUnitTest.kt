package com.tusuploaderservice.services

import com.tusuploaderservice.models.DocumentEvent
import com.tusuploaderservice.models.EventType
import com.tusuploaderservice.repositories.DocumentEventRepository
import io.micrometer.tracing.Span
import io.micrometer.tracing.TraceContext
import io.micrometer.tracing.Tracer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class DocumentEventServiceUnitTest {

    private lateinit var repository: DocumentEventRepository
    private lateinit var tracer: Tracer
    private lateinit var documentEventService: DocumentEventService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tracer = mockk()
        documentEventService = DocumentEventService(repository, tracer)
    }

    @Test
    fun `recordEvent saves an event with a trace id if present`() {
        val fileId = UUID.randomUUID()
        val expectedTraceId = "trace-1234"
        val span: Span = mockk()
        val context: TraceContext = mockk()
        
        every { tracer.currentSpan() } returns span
        every { span.context() } returns context
        every { context.traceId() } returns expectedTraceId
        
        every { repository.save(any()) } answers { firstArg() }

        val event = documentEventService.recordEvent(fileId, EventType.UPLOAD_STARTED, "Test Message")

        assertNotNull(event)
        assertEquals(fileId, event.fileId)
        assertEquals(EventType.UPLOAD_STARTED, event.eventType)
        assertEquals("Test Message", event.message)
        assertEquals(expectedTraceId, event.traceId)

        verify(exactly = 1) { repository.save(any()) }
    }

    @Test
    fun `recordEvent saves an event without a trace id if not present`() {
        val fileId = UUID.randomUUID()
        
        every { tracer.currentSpan() } returns null
        every { repository.save(any()) } answers { firstArg() }

        val event = documentEventService.recordEvent(fileId, EventType.UPLOAD_COMPLETED)

        assertNotNull(event)
        assertEquals(fileId, event.fileId)
        assertEquals(EventType.UPLOAD_COMPLETED, event.eventType)
        assertNull(event.message)
        assertNull(event.traceId)

        verify(exactly = 1) { repository.save(any()) }
    }

    @Test
    fun `getTimeline returns events for a valid file id`() {
        val fileId = UUID.randomUUID()
        val events = listOf(
            DocumentEvent(fileId = fileId, eventType = EventType.UPLOAD_STARTED),
            DocumentEvent(fileId = fileId, eventType = EventType.UPLOAD_COMPLETED)
        )
        
        every { repository.findByFileIdOrderByCreatedAtAsc(fileId) } returns events

        val timeline = documentEventService.getTimeline(fileId)

        assertEquals(2, timeline.size)
        assertEquals(EventType.UPLOAD_STARTED, timeline[0].eventType)
        assertEquals(EventType.UPLOAD_COMPLETED, timeline[1].eventType)
        
        verify(exactly = 1) { repository.findByFileIdOrderByCreatedAtAsc(fileId) }
    }
}