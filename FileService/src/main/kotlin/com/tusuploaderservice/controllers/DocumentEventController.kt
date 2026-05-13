package com.tusuploaderservice.controllers
import com.tusuploaderservice.models.EventType
import com.tusuploaderservice.services.DocumentEventService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Document Events", description = "Endpoints for managing document events and timeline")
@RestController
class DocumentEventController(
    private val eventService: DocumentEventService
) {
    // 1. Endpoint per il FRONTEND (per disegnare la timeline)
    @Operation(summary = "Get document timeline", description = "Retrieves the event timeline for a specified document.")
    @GetMapping("/api/files/{fileId}/timeline")
    fun getDocumentTimeline(@PathVariable fileId: String) = eventService.getTimeline(UUID.fromString(fileId))

    // 2. Endpoint INTERNO (usato dall'AI Processing Service tramite WebClient)
    @Operation(summary = "Add an event natively", description = "Internal endpoint used by AI Processing Service to add a new document event.")
    @PostMapping("/api/internal/files/{fileId}/events")
    fun addEventFromInternalService(
        @PathVariable fileId: UUID,
        @RequestBody request: EventRequestDTO
    ) {
        eventService.recordEvent(fileId, request.eventType, request.message)
    }
}

data class EventRequestDTO(val eventType: EventType, val message: String?)