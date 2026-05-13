package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.*
import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.models.ProcessingEvent
import com.aiprocessingservice.repositories.ProcessingEventRepository
import io.micrometer.tracing.Tracer
import jakarta.persistence.criteria.Predicate
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.reactive.function.client.WebClient
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class PipelineMonitoringService(
    private val repository: ProcessingEventRepository,
    private val tracer: Tracer,
    private val webClient: WebClient,
    @Value("\${fileservice.base-url:http://localhost:8081}") private val fileServiceBaseUrl: String
) {
    private val logger = LoggerFactory.getLogger(PipelineMonitoringService::class.java)

    // salva un nuovo evento
    @Transactional
    fun recordEvent(
        fileId: UUID,
        fileVersionId: UUID,
        ownerUserId: UUID,
        eventType: EventType,
        traceId: String? = null,
        attemptNumber: Int = 1,
        durationMs: Long? = null,
        errorMessage: String? = null,
        errorDetails: String? = null
    ): ProcessingEvent {
        val currentTraceId = traceId ?: tracer.currentSpan()?.context()?.traceId()
        logger.info("[MONITORING] Recording event: type={}, fileId={}, attempt={}, traceId={}",
            eventType, fileId, attemptNumber, currentTraceId)

        val event = ProcessingEvent(
            fileId = fileId,
            fileVersionId = fileVersionId,
            ownerUserId = ownerUserId,
            eventType = eventType,
            attemptNumber = attemptNumber,
            durationMs = durationMs,
            errorMessage = errorMessage,
            errorDetails = errorDetails,
            traceId=currentTraceId
        )
        val savedEvent = repository.save(event)
        forwardEventToFileServiceTimeline(savedEvent)

        return savedEvent
    }

    private fun forwardEventToFileServiceTimeline(event: ProcessingEvent){
        try {
            // Costruiamo un messaggio leggibile per la timeline utente
            val messageBuilder = java.lang.StringBuilder()
            if (event.errorMessage != null) messageBuilder.append("Error: ${event.errorMessage}. ")
            if (event.attemptNumber > 1) messageBuilder.append("Attempt: ${event.attemptNumber}. ")
            if (event.durationMs != null) messageBuilder.append("Duration: ${event.durationMs}ms.")

            val payload = mapOf(
                "eventType" to event.eventType.name,
                "message" to messageBuilder.toString().trim().takeIf { it.isNotEmpty() }
            )

            // Effettuiamo una chiamata asincrona al File Service (fire-and-forget)
            webClient.post()
                .uri("$fileServiceBaseUrl/api/internal/files/${event.fileId}/events")
                .bodyValue(payload)
                .retrieve()
                .toBodilessEntity()
                .subscribe(
                    { logger.debug("[MONITORING] Event forwarded to FileService timeline for fileId=${event.fileId}") },
                    { err -> logger.warn("[MONITORING] Failed to forward event to FileService: ${err.message}") }
                )
        } catch (e: Exception) {
            logger.warn("[MONITORING] Exception while forwarding event: ${e.message}")
        }
    }

    // get di tutti gli eventi di un file
    fun getEventsByFileId(fileId: UUID): List<ProcessingEventDTO> {
        return repository.findByFileIdOrderByCreatedAtDesc(fileId)
            .map { it.toDTO() }
    }

    // get di eventi paginati e filtrati
    fun getFilteredEvents(filters: EventFilters): ProcessingEventsPageDTO {
        val pageable = PageRequest.of(
            filters.page,
            filters.size.coerceIn(1, 100),
            Sort.by(Sort.Direction.DESC, "createdAt")
        )

        val spec = buildSpecification(filters)
        val page = repository.findAll(spec, pageable)

        return ProcessingEventsPageDTO(
            content = page.content.map { it.toDTO() },
            totalElements = page.totalElements,
            totalPages = page.totalPages,
            page = filters.page,
            size = filters.size
        )
    }

    private fun buildSpecification(filters: EventFilters): Specification<ProcessingEvent> {
        return Specification { root, _, cb ->
            val predicates = mutableListOf<Predicate>()

            filters.fileId?.let {
                predicates.add(cb.equal(root.get<UUID>("fileId"), it))
            }
            filters.ownerUserId?.let {
                predicates.add(cb.equal(root.get<UUID>("ownerUserId"), it))
            }
            filters.eventType?.let {
                predicates.add(cb.equal(root.get<EventType>("eventType"), it))
            }
            filters.since?.let {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), it))
            }

            cb.and(*predicates.toTypedArray())
        }
    }

    // get statistiche
    fun getStats(since: Instant = Instant.now().minus(24, ChronoUnit.HOURS)): PipelineStatsDTO {
        val now = Instant.now()
        val eventCounts = repository.countByEventTypeSince(since)

        var successfulCount = 0L
        var aiProcessingFailedCount = 0L
        var unsupportedTypeCount = 0L
        var downloadFailedCount = 0L
        var retryAttemptedCount = 0L
        var total = 0L

        eventCounts.forEach { row ->
            val eventType = row[0] as EventType
            val count = row[1] as Long
            total += count
            when (eventType) {
                EventType.PROCESSING_COMPLETED -> successfulCount = count
                EventType.RETRY_EXHAUSTED -> aiProcessingFailedCount = count
                EventType.UNSUPPORTED_TYPE -> unsupportedTypeCount = count
                EventType.DOWNLOAD_FAILED -> downloadFailedCount = count
                EventType.RETRY_ATTEMPTED -> retryAttemptedCount = count
                else -> {} // altri tipi non influenzano le statistiche
            }
        }

        val totalFailedCount = aiProcessingFailedCount + unsupportedTypeCount + downloadFailedCount
        val avgDuration = repository.avgProcessingDurationByEventType(EventType.PROCESSING_COMPLETED, since)

        val successRate = if (successfulCount + totalFailedCount > 0) {
            successfulCount.toDouble() / (successfulCount + totalFailedCount) * 100
        } else 0.0

        val aiSuccessRate = if (successfulCount + aiProcessingFailedCount > 0) {
            successfulCount.toDouble() / (successfulCount + aiProcessingFailedCount) * 100
        } else 0.0

        return PipelineStatsDTO(
            totalEvents = total,
            successfulCount = successfulCount,
            totalFailedCount = totalFailedCount,
            aiProcessingFailedCount = aiProcessingFailedCount,
            unsupportedTypeCount = unsupportedTypeCount,
            downloadFailedCount = downloadFailedCount,
            retryAttemptedCount = retryAttemptedCount,
            avgProcessingTimeMs = avgDuration,
            successRate = successRate,
            aiSuccessRate = aiSuccessRate,
            periodStart = since,
            periodEnd = now
        )
    }
}
