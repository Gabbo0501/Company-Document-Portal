package com.apigateway.controllers

import com.apigateway.dtos.SystemHealthResponseDto
import com.apigateway.services.SystemHealthAggregatorService
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag

@Tag(name = "System Health", description = "Endpoints for checking system health across microservices")
@RestController
@RequestMapping("/api/admin/system-health")
class SystemHealthController(
    private val systemHealthAggregatorService: SystemHealthAggregatorService
) {

    @Operation(summary = "Get system health", description = "Aggregates health information from various microservices. Optional force-refresh parameter available.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved system health"),
        ApiResponse(responseCode = "403", description = "Access denied - Admin role required")
    ])
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    fun getSystemHealth(
        @RequestParam(name = "refresh", defaultValue = "false") refresh: Boolean
    ): SystemHealthResponseDto {
        return systemHealthAggregatorService.getSystemHealth(forceRefresh = refresh)
    }
}
