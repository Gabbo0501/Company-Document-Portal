package com.aiprocessingservice.controllers

import com.aiprocessingservice.dtos.AiInsightsDTO
import com.aiprocessingservice.services.AiInsightsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.temporal.ChronoUnit

@Tag(name = "AI Insights", description = "API for retrieving AI-generated insights and summaries")
@RestController
@RequestMapping("/api/admin/ai-insights")
class AiInsightsController(private val aiInsightsService: AiInsightsService) {

    @Operation(summary = "Get global insights summary", description = "Retrieves an aggregated summary of AI insights within an optional time window.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved insights summary"),
        ApiResponse(responseCode = "403", description = "Access denied - Admin role required")
    ])
    @GetMapping("/summary")
    @PreAuthorize("hasRole('ADMIN')")
    fun getSummary(
        @RequestParam(required = false) since: Int?
    ): ResponseEntity<AiInsightsDTO> {
        val safeHours = since?.coerceIn(1, 365)
        val sinceInstant = safeHours?.let { Instant.now().minus(it.toLong(), ChronoUnit.HOURS) }
        return ResponseEntity.ok(aiInsightsService.getGlobalInsights(sinceInstant))
    }
}
