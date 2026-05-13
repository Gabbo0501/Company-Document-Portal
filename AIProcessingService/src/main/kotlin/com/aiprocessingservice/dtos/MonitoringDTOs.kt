package com.aiprocessingservice.dtos

import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.models.ProcessingEvent
import java.time.Instant
import java.util.UUID


data class ProcessingEventDTO(
    val id: UUID,
    val fileId: UUID,
    val fileVersionId: UUID,
    val ownerUserId: UUID,
    val eventType: EventType,
    val attemptNumber: Int,
    val durationMs: Long?,
    val errorMessage: String?,
    val createdAt: Instant,
    val traceId: String? = null
)

// Eventi paginati
data class ProcessingEventsPageDTO(
    val content: List<ProcessingEventDTO>,
    val totalElements: Long,
    val totalPages: Int,
    val page: Int,
    val size: Int
)

// Statistiche
data class PipelineStatsDTO(
    val totalEvents: Long,
    val successfulCount: Long,          // PROCESSING_COMPLETED
    val totalFailedCount: Long,         // RETRY_EXHAUSTED + UNSUPPORTED_TYPE + DOWNLOAD_FAILED
    val aiProcessingFailedCount: Long,  // RETRY_EXHAUSTED
    val unsupportedTypeCount: Long,     // UNSUPPORTED_TYPE
    val downloadFailedCount: Long,      // DOWNLOAD_FAILED
    val retryAttemptedCount: Long,      // RETRY_ATTEMPTED
    val avgProcessingTimeMs: Double?,
    val successRate: Double,            // PROCESSING_COMPLETED / (PROCESSING_COMPLETED + totalFailedCount)
    val aiSuccessRate: Double,          // PROCESSING_COMPLETED / (PROCESSING_COMPLETED + RETRY_EXHAUSTED)
    val periodStart: Instant,
    val periodEnd: Instant
)

// Richiesta eventi filtrati e paginati
data class EventFilters(
    val fileId: UUID? = null,
    val ownerUserId: UUID? = null,
    val eventType: EventType? = null,
    val since: Instant? = null,
    val page: Int = 0,
    val size: Int = 20
)

// Risposta dopo il retry manuale
data class ManualRetryResponse(
    val success: Boolean,
    val message: String,
    val fileId: UUID
)

data class TokenBudgetUsageDTO(
    val name: String,
    val team: String? = null,
    val budgetTokens: Long,
    val usedTokens: Long,
    val remainingTokens: Long,
    val usagePercentage: Double,
    val throttledRequestCount: Long,
)

data class TokenGovernanceSummaryDTO(
    val periodStart: Instant,
    val periodEnd: Instant,
    val totalBudgetTokens: Long,
    val totalUsedTokens: Long,
    val totalRemainingTokens: Long,
    val totalUsagePercentage: Double,
    val estimatedBurnRateTokensPerHour: Double,
    val throttledRequestCount: Long,
    val http429Count: Long,
    val throttledRequestRate: Double,
    val users: List<TokenBudgetUsageDTO>,
    val teams: List<TokenBudgetUsageDTO>,
)

fun ProcessingEvent.toDTO() = ProcessingEventDTO(
    id = id!!,
    fileId = fileId,
    fileVersionId = fileVersionId,
    ownerUserId = ownerUserId,
    eventType = eventType,
    attemptNumber = attemptNumber,
    durationMs = durationMs,
    errorMessage = errorMessage,
    createdAt = createdAt,
    traceId = traceId
)