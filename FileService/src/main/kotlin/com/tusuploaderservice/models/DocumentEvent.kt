package com.tusuploaderservice.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "document_events")
class DocumentEvent (
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "file_id", nullable = false)
    var fileId: UUID? = null,

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    var eventType: EventType? = null,

    @Column(name = "message", length = 2000)
    var message: String? = null,

    // Questo è l'anello di congiunzione tra Business e Infrastruttura (OpenTelemetry)
    @Column(name = "trace_id")
    var traceId: String? = null,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now()

)
enum class EventType {
    // Eventi del File Service
    UPLOAD_STARTED, UPLOAD_COMPLETED, DOWNLOADED,
    // Eventi dell'AI Processing
    PROCESSING_STARTED, AI_ANALYSIS_COMPLETED, RETRY_ATTEMPTED, ERROR,
    // Aggiungi questi che l'AI ti sta inviando!
    PROCESSING_COMPLETED, RETRY_EXHAUSTED, UNSUPPORTED_TYPE, DOWNLOAD_FAILED
}