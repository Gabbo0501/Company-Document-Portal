package com.apigateway.controllers

import com.apigateway.dtos.HealthStatus
import com.apigateway.dtos.HealthSummaryDto
import com.apigateway.dtos.SystemHealthResponseDto
import com.apigateway.services.SystemHealthAggregatorService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant

class SystemHealthControllerTest {

    private lateinit var service: SystemHealthAggregatorService
    private lateinit var controller: SystemHealthController

    private val fakeResponse = SystemHealthResponseDto(
        status = HealthStatus.UP,
        timestamp = Instant.now(),
        stale = false,
        summary = HealthSummaryDto(up = 2, degraded = 0, down = 0),
        components = emptyList()
    )

    @BeforeEach
    fun setup() {
        service = mockk()
        controller = SystemHealthController(service)
    }

    @Test
    fun `getSystemHealth delegates to service with refresh false by default`() {
        every { service.getSystemHealth(forceRefresh = false) } returns fakeResponse
        val result = controller.getSystemHealth(refresh = false)
        assertThat(result.status).isEqualTo(HealthStatus.UP)
        verify { service.getSystemHealth(forceRefresh = false) }
    }

    @Test
    fun `getSystemHealth passes refresh true to service`() {
        every { service.getSystemHealth(forceRefresh = true) } returns fakeResponse
        controller.getSystemHealth(refresh = true)
        verify { service.getSystemHealth(forceRefresh = true) }
    }
}