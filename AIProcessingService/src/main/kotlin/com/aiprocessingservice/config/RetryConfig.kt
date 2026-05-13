package com.aiprocessingservice.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration

/**
 * Configuration properties for AI processing retry behavior.
 * 
 * The retry strategy uses exponential backoff:
 * - First retry: after initialDelayMs (default 1000ms)
 * - Second retry: after initialDelayMs * multiplier (default 2000ms)
 * - Third retry: after initialDelayMs * multiplier^2 (default 4000ms)
 * - And so on, capped at maxDelayMs
 */
@Configuration
@ConfigurationProperties(prefix = "ai-processing.retry")
class RetryConfig {
    /** Maximum number of retry attempts before marking as FAILED */
    var maxAttempts: Int = 3

    /** Initial delay in milliseconds before first retry */
    var initialDelayMs: Long = 1000

    /** Maximum delay in milliseconds between retries */
    var maxDelayMs: Long = 10000

    /** Multiplier for exponential backoff */
    var multiplier: Double = 2.0

    /**
     * Calculate delay for a specific retry attempt using exponential backoff.
     * @param attempt The current attempt number (1-based)
     * @return Delay in milliseconds
     */
    fun calculateDelay(attempt: Int): Long {
        val delay = (initialDelayMs * Math.pow(multiplier, (attempt - 1).toDouble())).toLong()
        return minOf(delay, maxDelayMs)
    }
}
