package com.apigateway.dtos

import java.time.Instant

enum class HealthStatus {
    UP,
    DEGRADED,
    DOWN
}

data class HealthSummaryDto(
    val up: Int,
    val degraded: Int,
    val down: Int
)

data class ComponentHealthDto(
    val name: String,
    val type: String,
    val critical: Boolean,
    val status: HealthStatus,
    val cause: String?,
    val latencyMs: Long,
    val checkedAt: Instant
)

data class SystemHealthResponseDto(
    val status: HealthStatus,
    val timestamp: Instant,
    val stale: Boolean,
    val summary: HealthSummaryDto,
    val components: List<ComponentHealthDto>
)
