package com.apigateway.services

import com.apigateway.config.CheckMode
import com.apigateway.config.SystemHealthComponentProperties
import com.apigateway.config.SystemHealthProperties
import com.apigateway.dtos.ComponentHealthDto
import com.apigateway.dtos.HealthStatus
import com.apigateway.dtos.HealthSummaryDto
import com.apigateway.dtos.SystemHealthResponseDto
import org.springframework.stereotype.Service
import java.net.InetSocketAddress
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

@Service
class SystemHealthAggregatorService(
    private val properties: SystemHealthProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val httpClient: HttpClient = HttpClient.newBuilder().build()
    private val lock = Any()
    private val cachedSnapshot = AtomicReference<SystemHealthResponseDto?>(null)
    private val lastRefreshAt = AtomicReference<Instant?>(null)

    fun getSystemHealth(forceRefresh: Boolean): SystemHealthResponseDto {
        val now = Instant.now(clock)
        val cached = cachedSnapshot.get()
        val refreshedAt = lastRefreshAt.get()

        if (!forceRefresh && cached != null && refreshedAt != null && Duration.between(refreshedAt, now) < properties.refreshInterval) {
            return cached.copy(stale = Duration.between(refreshedAt, now) > properties.staleAfter)
        }

        synchronized(lock) {
            val secondReadCached = cachedSnapshot.get()
            val secondReadRefresh = lastRefreshAt.get()
            val refreshedNow = Instant.now(clock)

            if (!forceRefresh && secondReadCached != null && secondReadRefresh != null && Duration.between(secondReadRefresh, refreshedNow) < properties.refreshInterval) {
                return secondReadCached.copy(stale = Duration.between(secondReadRefresh, refreshedNow) > properties.staleAfter)
            }

            val computed = computeSnapshot(refreshedNow)
            cachedSnapshot.set(computed)
            lastRefreshAt.set(refreshedNow)
            return computed
        }
    }

    private fun computeSnapshot(now: Instant): SystemHealthResponseDto {
        val components = properties.components
            .map { checkComponent(it) }
            .sortedBy { it.name }

        val summary = HealthSummaryDto(
            up = components.count { it.status == HealthStatus.UP },
            degraded = components.count { it.status == HealthStatus.DEGRADED },
            down = components.count { it.status == HealthStatus.DOWN }
        )

        val globalStatus = deriveGlobalStatus(components)

        return SystemHealthResponseDto(
            status = globalStatus,
            timestamp = now,
            stale = false,
            summary = summary,
            components = components
        )
    }

    private fun deriveGlobalStatus(components: List<ComponentHealthDto>): HealthStatus {
        val criticalDown = components.any { it.critical && it.status == HealthStatus.DOWN }
        if (criticalDown) {
            return HealthStatus.DOWN
        }

        val hasIssues = components.any { it.status == HealthStatus.DOWN || it.status == HealthStatus.DEGRADED }
        if (hasIssues) {
            return HealthStatus.DEGRADED
        }

        return HealthStatus.UP
    }

    private fun checkComponent(component: SystemHealthComponentProperties): ComponentHealthDto {
        val start = Instant.now(clock)

        return try {
            when (component.check.mode) {
                CheckMode.HTTP -> httpCheck(component, start)
                CheckMode.TCP -> tcpCheck(component, start)
            }
        } catch (ex: Exception) {
            buildResult(
                component = component,
                status = HealthStatus.DOWN,
                cause = ex.message ?: ex.javaClass.simpleName,
                start = start
            )
        }
    }

    private fun httpCheck(component: SystemHealthComponentProperties, start: Instant): ComponentHealthDto {
        val targetUrl = component.check.url
            ?: return buildResult(component, HealthStatus.DOWN, "Missing URL for HTTP check", start)

        val request = HttpRequest.newBuilder()
            .uri(URI.create(targetUrl))
            .timeout(component.check.timeout)
            .GET()
            .build()

        return try {
            val response = httpClient.send(request, HttpResponse.BodyHandlers.discarding())
            val statusCode = response.statusCode()

            buildHttpStatusResult(component, statusCode, start)
        } catch (timeout: HttpTimeoutException) {
            buildResult(component, HealthStatus.DOWN, "Timeout after ${component.check.timeout.toMillis()}ms", start)
        } catch (ex: Exception) {
            // In alcuni ambienti java.net.http.HttpClient puo' fallire in modo intermittente (Langfuse)
            // con errori di parsing header (es. "HTTP/1.1 header parser received no bytes"),
            // pur con endpoint realmente raggiungibile. In quel caso usiamo una seconda
            // strategia di lettura per evitare falsi DOWN.
            val fallbackStatus = tryHttpUrlConnection(targetUrl, component.check.timeout)
            if (fallbackStatus != null) {
                return buildHttpStatusResult(component, fallbackStatus, start)
            }

            val cause = ex.message ?: ex.javaClass.simpleName
            buildResult(component, HealthStatus.DOWN, cause, start)
        }
    }

    private fun buildHttpStatusResult(
        component: SystemHealthComponentProperties,
        statusCode: Int,
        start: Instant
    ): ComponentHealthDto {
        return when {
            statusCode in 200..299 -> buildResult(component, HealthStatus.UP, "HTTP $statusCode", start)
            statusCode in 300..399 -> buildResult(component, HealthStatus.UP, "HTTP $statusCode redirect", start)
            statusCode == 401 || statusCode == 403 ->
                buildResult(component, HealthStatus.UP, "HTTP $statusCode unauthorized (secured endpoint)", start)
            statusCode in 400..499 -> buildResult(component, HealthStatus.DEGRADED, "HTTP $statusCode", start)
            else -> buildResult(component, HealthStatus.DOWN, "HTTP $statusCode", start)
        }
    }

    private fun tryHttpUrlConnection(targetUrl: String, timeout: Duration): Int? {
        val connection = (URI.create(targetUrl).toURL().openConnection() as? HttpURLConnection) ?: return null
        return try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.connectTimeout = timeout.toMillis().toInt()
            connection.readTimeout = timeout.toMillis().toInt()
            connection.responseCode
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun tcpCheck(component: SystemHealthComponentProperties, start: Instant): ComponentHealthDto {
        val host = component.check.host
            ?: return buildResult(component, HealthStatus.DOWN, "Missing host for TCP check", start)
        val port = component.check.port
            ?: return buildResult(component, HealthStatus.DOWN, "Missing port for TCP check", start)

        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), component.check.timeout.toMillis().toInt())
            }
            buildResult(component, HealthStatus.UP, null, start)
        } catch (socketEx: Exception) {
            val cause = socketEx.message ?: "Connection failed"
            buildResult(component, HealthStatus.DOWN, cause, start)
        }
    }

    private fun buildResult(
        component: SystemHealthComponentProperties,
        status: HealthStatus,
        cause: String?,
        start: Instant
    ): ComponentHealthDto {
        val checkedAt = Instant.now(clock)
        val latency = Duration.between(start, checkedAt).toMillis().coerceAtLeast(0)

        return ComponentHealthDto(
            name = component.name,
            type = component.type.name.lowercase(),
            critical = component.critical,
            status = status,
            cause = cause,
            latencyMs = latency,
            checkedAt = checkedAt
        )
    }
}
