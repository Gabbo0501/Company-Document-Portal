package com.tusuploaderservice.services
import com.tusuploaderservice.models.DocumentEvent
import com.tusuploaderservice.models.EventType
import com.tusuploaderservice.repositories.DocumentEventRepository
import io.micrometer.tracing.Tracer
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class DocumentEventService(
    private val repository: DocumentEventRepository,
    private val tracer: Tracer // Iniettiamo il tracer per prendere l'ID di OpenTelemetry
) {
    fun recordEvent(fileId: UUID, eventType: EventType, message: String? = null): DocumentEvent {
        // Estraiamo il traceId corrente (se esiste in questo contesto)
        val currentTraceId = tracer.currentSpan()?.context()?.traceId()

        val event = DocumentEvent(
            fileId = fileId,
            eventType = eventType,
            message = message,
            traceId = currentTraceId
        )
        return repository.save(event)
    }

    fun getTimeline(fileId: UUID): List<DocumentEvent> {
        return repository.findByFileIdOrderByCreatedAtAsc(fileId)
    }
}