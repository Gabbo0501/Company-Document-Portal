package com.aiprocessingservice.controllers

import com.aiprocessingservice.dtos.EventFilters
import com.aiprocessingservice.dtos.ProcessingEventDTO
import com.aiprocessingservice.dtos.ProcessingEventsPageDTO
import com.aiprocessingservice.dtos.PipelineStatsDTO
import com.aiprocessingservice.dtos.TokenGovernanceSummaryDTO
import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.services.PipelineMonitoringService
import com.aiprocessingservice.services.TokenGovernanceService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Tag(name = "Pipeline Monitoring", description = "API for monitoring AI processing pipelines")
@RestController
@RequestMapping("/api/admin/monitoring")
class PipelineMonitoringController(
    private val monitoringService: PipelineMonitoringService,
    private val tokenGovernanceService: TokenGovernanceService,
) {
    private val logger = LoggerFactory.getLogger(PipelineMonitoringController::class.java)


    @Operation(
        summary = "Get processing events",
        description = "Retrieve paginated list of processing events with optional filters"
    )
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved events"),
        ApiResponse(responseCode = "403", description = "Access denied - Admin role required")
    ])
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/events")
    fun getEvents(
        @RequestParam(required = false) fileId: UUID?,
        @RequestParam(required = false) ownerUserId: UUID?,
        @RequestParam(required = false) eventType: String?,
        @RequestParam(required = false) since: Int?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): ResponseEntity<ProcessingEventsPageDTO> {
        logger.info("[MONITORING_CONTROLLER] Getting events with filters: fileId={}, eventType={}, since={}",
            fileId, eventType, since)

        val filters = parseEventFilterParams(fileId, ownerUserId, eventType, since, page, size)
        return ResponseEntity.ok(monitoringService.getFilteredEvents(filters))
    }


    @Operation(
        summary = "Get events for specific file",
        description = "Retrieve all processing events for a specific file"
    )
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved file events"),
        ApiResponse(responseCode = "403", description = "Access denied")
    ])
    @PreAuthorize("hasAnyRole('ADMIN')")
    @GetMapping("/events/file/{fileId}")
    fun getEventsByFile(@PathVariable fileId: UUID): ResponseEntity<List<ProcessingEventDTO>> {
        logger.info("[MONITORING_CONTROLLER] Getting events for file: {}", fileId)
        return ResponseEntity.ok(monitoringService.getEventsByFileId(fileId))
    }

    
    @Operation(
        summary = "Get pipeline statistics",
        description = "Retrieve aggregate statistics for pipeline processing"
    )
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved statistics"),
        ApiResponse(responseCode = "403", description = "Access denied - Admin role required")
    ])
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/stats")
    fun getStats(
        @RequestParam(defaultValue = "24") since: Int
    ): ResponseEntity<PipelineStatsDTO> {
        logger.info("[MONITORING_CONTROLLER] Getting stats for last {} hours", since)
        val safeHours = since.coerceIn(1, 365)
        val sinceInstant = Instant.now().minus(safeHours.toLong(), ChronoUnit.HOURS)
        return ResponseEntity.ok(monitoringService.getStats(sinceInstant))
    }

    @Operation(
        summary = "Get token governance metrics",
        description = "Retrieve token quota, residual budget, throttling/429 counters and user/team budget usage"
    )
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved token governance metrics"),
        ApiResponse(responseCode = "403", description = "Access denied - Admin role required")
    ])
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/token-governance")
    fun getTokenGovernance(
        @RequestParam(defaultValue = "24") since: Int,
    ): ResponseEntity<TokenGovernanceSummaryDTO> {
        val safeHours = since.coerceIn(1, 365)
        val sinceInstant = Instant.now().minus(safeHours.toLong(), ChronoUnit.HOURS)
        return ResponseEntity.ok(tokenGovernanceService.getSummary(sinceInstant))
    }

    private fun parseEventFilterParams(
        fileId: UUID?,
        ownerUserId: UUID?,
        eventType: String?,
        since: Int?,
        page: Int,
        size: Int
    ): EventFilters {
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, 100)
        val safeHours = since?.coerceIn(1, 365)

        val parsedEventType = eventType?.let { et ->
            try {
                EventType.valueOf(et.uppercase())
            } catch (_: IllegalArgumentException) {
                logger.warn("[MONITORING_CONTROLLER] Invalid eventType: {}", et)
                null
            }
        }

        val sinceInstant = safeHours?.let { Instant.now().minus(it.toLong(), ChronoUnit.HOURS) }

        return EventFilters(
            fileId = fileId,
            ownerUserId = ownerUserId,
            eventType = parsedEventType,
            since = sinceInstant,
            page = safePage,
            size = safeSize
        )
    }
}
