package com.aiprocessingservice.models

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import java.time.Instant
import java.util.UUID

enum class EventType {
    PROCESSING_STARTED,      // Inizio processing
    PROCESSING_COMPLETED,    // Successo
    RETRY_ATTEMPTED,         // Tentativo i-esimo fallito
    RETRY_EXHAUSTED,         // Tutti i retry terminati, fail definitivo
    DOWNLOAD_FAILED,         // Download non riuscito
    UNSUPPORTED_TYPE         // Tipo di file non supportato
}

@Entity
@Table(name = "processing_events")
class ProcessingEvent(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "file_id", nullable = false)
    var fileId: UUID = UUID.randomUUID(),

    @Column(name = "file_version_id", nullable = false)
    var fileVersionId: UUID = UUID.randomUUID(),

    @Column(name = "owner_user_id", nullable = false)
    var ownerUserId: UUID = UUID.randomUUID(),

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 50)
    var eventType: EventType = EventType.PROCESSING_STARTED,

    @Column(name = "attempt_number", nullable = false)
    var attemptNumber: Int = 1,

    @Column(name = "duration_ms")
    var durationMs: Long? = null,

    @Column(name = "error_message", columnDefinition = "TEXT")
    var errorMessage: String? = null,

    @Column(name = "error_details", columnDefinition = "TEXT")
    var errorDetails: String? = null,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    @Column(name = "trace_id")
    var traceId: String? = null
)