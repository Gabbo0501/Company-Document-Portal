package com.aiprocessingservice.services

import com.aiprocessingservice.config.RetryConfig
import com.aiprocessingservice.dtos.AiProcessingStatus
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiStatusTransitionUnitTest {

    private lateinit var retryConfig: RetryConfig

    @BeforeEach
    fun setup() {
        retryConfig = RetryConfig().apply {
            maxAttempts = 3
            initialDelayMs = 100
            maxDelayMs = 500
            multiplier = 2.0
        }
    }

    @Test
    fun `AiProcessingStatus PENDING should be the initial state`() {
        val status = AiProcessingStatus.PENDING
        assertEquals("PENDING", status.name)
    }

    @Test
    fun `AiProcessingStatus PROCESSING should indicate work in progress`() {
        val status = AiProcessingStatus.PROCESSING
        assertEquals("PROCESSING", status.name)
    }

    @Test
    fun `AiProcessingStatus COMPLETED should indicate success`() {
        val status = AiProcessingStatus.COMPLETED
        assertEquals("COMPLETED", status.name)
    }

    @Test
    fun `AiProcessingStatus FAILED should indicate error`() {
        val status = AiProcessingStatus.FAILED
        assertEquals("FAILED", status.name)
    }

    @Test
    fun `AiProcessingStatus UNSUPPORTED should indicate unsupported content`() {
        val status = AiProcessingStatus.UNSUPPORTED
        assertEquals("UNSUPPORTED", status.name)
    }

    @Test
    fun `RetryConfig should have default values`() {
        val config = RetryConfig()
        assertEquals(3, config.maxAttempts)
        assertEquals(1000L, config.initialDelayMs)
        assertEquals(10000L, config.maxDelayMs)
        assertEquals(2.0, config.multiplier)
    }

    @Test
    fun `calculateDelay should return initial delay for first attempt`() {
        val delay = retryConfig.calculateDelay(1)
        assertEquals(100L, delay)
    }

    @Test
    fun `calculateDelay should apply exponential backoff for second attempt`() {
        val delay = retryConfig.calculateDelay(2)
        assertEquals(200L, delay) // 100 * 2^1 = 200
    }

    @Test
    fun `calculateDelay should apply exponential backoff for third attempt`() {
        val delay = retryConfig.calculateDelay(3)
        assertEquals(400L, delay) // 100 * 2^2 = 400
    }

    @Test
    fun `calculateDelay should cap at maxDelayMs`() {
        retryConfig.maxDelayMs = 150
        val delay = retryConfig.calculateDelay(3)
        assertEquals(150L, delay) // Capped at 150
    }

    @Test
    fun `calculateDelay should handle large attempt numbers`() {
        val delay = retryConfig.calculateDelay(10)
        assertEquals(500L, delay) // Should be capped at maxDelayMs
    }

    @Test
    fun `valid transition from PENDING to PROCESSING`() {
        val initialStatus = AiProcessingStatus.PENDING
        val nextStatus = AiProcessingStatus.PROCESSING

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from PENDING to COMPLETED`() {
        val initialStatus = AiProcessingStatus.PENDING
        val nextStatus = AiProcessingStatus.COMPLETED

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from PENDING to FAILED`() {
        val initialStatus = AiProcessingStatus.PENDING
        val nextStatus = AiProcessingStatus.FAILED

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from PENDING to UNSUPPORTED`() {
        val initialStatus = AiProcessingStatus.PENDING
        val nextStatus = AiProcessingStatus.UNSUPPORTED

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from PROCESSING to COMPLETED`() {
        val initialStatus = AiProcessingStatus.PROCESSING
        val nextStatus = AiProcessingStatus.COMPLETED

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from PROCESSING to FAILED`() {
        val initialStatus = AiProcessingStatus.PROCESSING
        val nextStatus = AiProcessingStatus.FAILED

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `valid transition from FAILED to PENDING on retry`() {
        val initialStatus = AiProcessingStatus.FAILED
        val nextStatus = AiProcessingStatus.PENDING

        assertTrue(isValidTransition(initialStatus, nextStatus))
    }

    @Test
    fun `COMPLETED should be a terminal state`() {
        val status = AiProcessingStatus.COMPLETED
        assertTrue(isTerminalState(status))
    }

    @Test
    fun `UNSUPPORTED should be a terminal state`() {
        val status = AiProcessingStatus.UNSUPPORTED
        assertTrue(isTerminalState(status))
    }

    @Test
    fun `FAILED should allow retry`() {
        val status = AiProcessingStatus.FAILED
        assertTrue(canRetry(status))
    }

    @Test
    fun `COMPLETED should not allow retry`() {
        val status = AiProcessingStatus.COMPLETED
        assertTrue(!canRetry(status))
    }

    @Test
    fun `UNSUPPORTED should not allow retry`() {
        val status = AiProcessingStatus.UNSUPPORTED
        // Unsupported content types should not be retried
        assertTrue(!canRetry(status))
    }

    private fun isValidTransition(from: AiProcessingStatus, to: AiProcessingStatus): Boolean {
        return when (from) {
            AiProcessingStatus.PENDING -> to in listOf(
                AiProcessingStatus.PROCESSING,
                AiProcessingStatus.COMPLETED,
                AiProcessingStatus.FAILED,
                AiProcessingStatus.UNSUPPORTED
            )
            AiProcessingStatus.PROCESSING -> to in listOf(
                AiProcessingStatus.COMPLETED,
                AiProcessingStatus.FAILED
            )
            AiProcessingStatus.FAILED -> to == AiProcessingStatus.PENDING
            AiProcessingStatus.COMPLETED -> false
            AiProcessingStatus.UNSUPPORTED -> false
        }
    }

    private fun isTerminalState(status: AiProcessingStatus): Boolean {
        return status in listOf(AiProcessingStatus.COMPLETED, AiProcessingStatus.UNSUPPORTED)
    }

    private fun canRetry(status: AiProcessingStatus): Boolean {
        return status == AiProcessingStatus.FAILED
    }
}