package com.aiprocessingservice.services

import com.aiprocessingservice.config.TokenGovernanceProperties
import com.aiprocessingservice.dtos.TokenBudgetUsageDTO
import com.aiprocessingservice.dtos.TokenGovernanceSummaryDTO
import com.fasterxml.jackson.databind.JsonNode
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import org.springframework.web.util.UriComponentsBuilder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Service
class TokenGovernanceService(
    @Qualifier("webClient") private val authorizedWebClient: WebClient,
    @Qualifier("plainWebClient") private val webClient: WebClient,
    private val tokenGovernanceProperties: TokenGovernanceProperties,
    @Value("\${langfuse.public-key}") private val publicKey: String,
    @Value("\${langfuse.secret-key}") private val secretKey: String,
    @Value("\${langfuse.base-url}") private val baseUrl: String,
    @Value("\${userservice.base-url:http://localhost:8082}") private val userServiceBaseUrl: String,
) {
    companion object {
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 25
        private const val EMPTY_DEPARTMENT = "__NONE__"
    }


    private data class TraceContext(
        val traceId: String,
        val userId: String?,
        val userName: String,
        val department: String?,
    )

    private data class UsageAccumulator(
        var usedTokens: Long = 0,
        var throttledRequests: Long = 0,
    )

    private data class UserDepartmentDTO(
        val department: String? = null,
    )

    private val departmentCache = ConcurrentHashMap<String, String>()

    fun getSummary(since: Instant): TokenGovernanceSummaryDTO {
        val traces = fetchTraceContexts(since)
        val traceById = traces.associateBy { it.traceId }
        val userIdByName = traces
            .groupBy { it.userName }
            .mapValues { (_, values) -> values.firstNotNullOfOrNull { it.userId } }

        val userUsage = mutableMapOf<String, UsageAccumulator>()
        val teamUsage = mutableMapOf<String, UsageAccumulator>()

        var totalUsedTokens = 0L
        var totalObservations = 0L
        var throttledRequestCount = 0L
        var http429Count = 0L

        fetchPaginated(
            path = "/api/public/observations",
            initialQuery = mapOf("limit" to PAGE_SIZE, "type" to "GENERATION"),
        ).forEach { observation ->
            val traceId = observation.path("traceId").asText("")
            if (traceId.isBlank()) return@forEach
            val traceContext = traceById[traceId] ?: return@forEach

            val tokens = extractTokenCount(observation)
            totalUsedTokens += tokens
            totalObservations += 1

            val isThrottled = isThrottledObservation(observation)
            val isHttp429 = isHttp429Observation(observation)

            if (isThrottled) throttledRequestCount += 1
            if (isHttp429) http429Count += 1

            val userAcc = userUsage.getOrPut(traceContext.userName) { UsageAccumulator() }
            userAcc.usedTokens += tokens
            if (isThrottled) userAcc.throttledRequests += 1

            val teamName = resolveTeamForUser(traceContext.userName, traceContext.userId, traceContext.department)
            val teamAcc = teamUsage.getOrPut(teamName) { UsageAccumulator() }
            teamAcc.usedTokens += tokens
            if (isThrottled) teamAcc.throttledRequests += 1
        }

        val totalBudget = tokenGovernanceProperties.totalBudgetTokens
        val totalRemaining = (totalBudget - totalUsedTokens).coerceAtLeast(0)

        val users = userUsage.entries
            .map { (user, usage) ->
                val departmentHint = traces.firstOrNull { it.userName == user }?.department
                val teamName = resolveTeamForUser(user, userIdByName[user], departmentHint)
                val budget = tokenGovernanceProperties.userBudgets[user] ?: tokenGovernanceProperties.defaultUserBudgetTokens
                toBudgetUsage(name = user, team = teamName, budget = budget, usage = usage)
            }
            .sortedByDescending { it.usedTokens }
            .take(10)

        val teams = teamUsage.entries
            .map { (team, usage) ->
                val budget = tokenGovernanceProperties.teamBudgets[team] ?: tokenGovernanceProperties.defaultTeamBudgetTokens
                toBudgetUsage(name = team, team = null, budget = budget, usage = usage)
            }
            .sortedByDescending { it.usedTokens }
            .take(10)

        val periodHours = ((Instant.now().epochSecond - since.epochSecond).coerceAtLeast(1) / 3600.0)

        return TokenGovernanceSummaryDTO(
            periodStart = since,
            periodEnd = Instant.now(),
            totalBudgetTokens = totalBudget,
            totalUsedTokens = totalUsedTokens,
            totalRemainingTokens = totalRemaining,
            totalUsagePercentage = formatPercent(totalUsedTokens, totalBudget),
            estimatedBurnRateTokensPerHour = formatDouble(totalUsedTokens / periodHours),
            throttledRequestCount = throttledRequestCount,
            http429Count = http429Count,
            throttledRequestRate = if (totalObservations == 0L) 0.0 else formatDouble(throttledRequestCount.toDouble() / totalObservations.toDouble()),
            users = users,
            teams = teams,
        )
    }

    private fun fetchTraceContexts(since: Instant): List<TraceContext> {
        return fetchPaginated(
            path = "/api/public/traces",
            initialQuery = mapOf("limit" to PAGE_SIZE),
        ).mapNotNull { traceNode ->
            val timestamp = parseInstant(traceNode.path("timestamp").asText(""))
            if (timestamp < since) return@mapNotNull null

            val traceId = traceNode.path("id").asText("")
            if (traceId.isBlank()) return@mapNotNull null

            val metadata = traceNode.path("metadata")
            val service = firstNonBlank(
                metadata.path("service").asText(null),
                "",
            ).lowercase(Locale.getDefault())
            val traceName = traceNode.path("name").asText("").lowercase(Locale.getDefault())
            val isAiTrace = service.contains("rag") || service.contains("file") || traceName.startsWith("rag-chat") || traceName.startsWith("ai-file-processing")
            if (!isAiTrace) return@mapNotNull null

            val userName = firstNonBlank(
                metadata.path("ownerUsername").asText(null),
                metadata.path("actorUsername").asText(null),
                metadata.path("userName").asText(null),
                metadata.path("ownerUserId").asText(null),
                metadata.path("actorUserId").asText(null),
                metadata.path("userId").asText(null),
                "Unknown user",
            )

            val userId = firstNonBlankOrNull(
                metadata.path("ownerUserId").asText(null),
                metadata.path("actorUserId").asText(null),
                metadata.path("userId").asText(null),
            )

            val department = firstNonBlankOrNull(
                metadata.path("ownerDepartment").asText(null),
                metadata.path("department").asText(null),
                traceNode.path("input").path("ownerDepartment").asText(null),
                traceNode.path("input").path("department").asText(null),
                traceNode.path("input").path("userDepartment").asText(null),
            )

            TraceContext(
                traceId = traceId,
                userId = userId,
                userName = userName,
                department = department,
            )
        }
    }

    private fun resolveTeamForUser(userName: String, userId: String? = null, departmentHint: String? = null): String {
        if (!departmentHint.isNullOrBlank()) {
            return departmentHint
        }

        val departmentFromService = resolveDepartmentFromUserService(userId)
        if (!departmentFromService.isNullOrBlank()) {
            return departmentFromService
        }

        return tokenGovernanceProperties.teamByUser[userName]
            ?: tokenGovernanceProperties.fallbackTeamName
    }

    private fun resolveDepartmentFromUserService(userId: String?): String? {
        val normalizedUserId = userId?.trim().orEmpty()
        if (normalizedUserId.isBlank()) return null

        val parsedUserId = runCatching { UUID.fromString(normalizedUserId) }.getOrNull() ?: return null
        val cacheKey = parsedUserId.toString()
        if (departmentCache.containsKey(cacheKey)) {
            val cached = departmentCache[cacheKey]
            return if (cached == EMPTY_DEPARTMENT) null else cached
        }

        val department = runCatching {
            authorizedWebClient.get()
                .uri("$userServiceBaseUrl/api/users/$parsedUserId")
                .retrieve()
                .bodyToMono<UserDepartmentDTO>()
                .block()
                ?.department
                ?.trim()
        }.getOrNull()

        departmentCache[cacheKey] = department ?: EMPTY_DEPARTMENT
        return department
    }

    private fun toBudgetUsage(name: String, team: String?, budget: Long, usage: UsageAccumulator): TokenBudgetUsageDTO {
        val remaining = (budget - usage.usedTokens).coerceAtLeast(0)
        return TokenBudgetUsageDTO(
            name = name,
            team = team,
            budgetTokens = budget,
            usedTokens = usage.usedTokens,
            remainingTokens = remaining,
            usagePercentage = formatPercent(usage.usedTokens, budget),
            throttledRequestCount = usage.throttledRequests,
        )
    }

    private fun fetchPaginated(path: String, initialQuery: Map<String, Any>): List<JsonNode> {
        val items = mutableListOf<JsonNode>()
        var page = 1

        repeat(MAX_PAGES) {
            val query = LinkedHashMap(initialQuery)
            query["page"] = page

            val response = webClient.get()
                .uri(buildPublicApiUrl(path, query))
                .header("Authorization", createAuthHeader())
                .retrieve()
                .bodyToMono<JsonNode>()
                .block()
                ?: return items

            val data = response.path("data")
            if (!data.isArray || data.isEmpty) return items

            data.forEach { items.add(it) }

            if (!hasNextPage(response, page, data.size())) {
                return items
            }

            page += 1
        }

        return items
    }

    private fun hasNextPage(response: JsonNode, currentPage: Int, currentBatchSize: Int): Boolean {
        val meta = response.path("meta")
        if (meta.isObject) {
            val page = if (meta.has("page")) meta.path("page").asInt(currentPage) else meta.path("currentPage").asInt(currentPage)
            val totalPages = when {
                meta.has("totalPages") -> meta.path("totalPages").asInt(0)
                meta.has("lastPage") -> meta.path("lastPage").asInt(0)
                else -> 0
            }
            if (totalPages > 0) {
                return page < totalPages
            }
        }

        return currentBatchSize >= PAGE_SIZE
    }

    private fun extractTokenCount(observationNode: JsonNode): Long {
        val usageCandidates = listOf(
            observationNode.path("usage"),
            observationNode.path("usageDetails"),
            observationNode.path("tokenUsage"),
        )

        usageCandidates.forEach { usageNode ->
            val parsed = extractUsageTotal(usageNode)
            if (parsed != null) return parsed
        }

        val promptTokens = observationNode.path("promptTokens").asLong(0)
        val completionTokens = observationNode.path("completionTokens").asLong(0)
        if (promptTokens > 0 || completionTokens > 0) {
            return promptTokens + completionTokens
        }

        return observationNode.path("totalTokens").asLong(0)
    }

    private fun extractUsageTotal(usageNode: JsonNode): Long? {
        if (!usageNode.isObject) return null

        val totalNode = usageNode.path("total")
        if (!totalNode.isMissingNode && !totalNode.isNull) {
            return totalNode.asLong(0)
        }

        val input = usageNode.path("input").asLong(0)
        val output = usageNode.path("output").asLong(0)
        if (input > 0 || output > 0) {
            return input + output
        }

        return null
    }

    private fun isThrottledObservation(observationNode: JsonNode): Boolean {
        val candidates = listOf(
            observationNode.path("statusMessage").asText(""),
            observationNode.path("status").asText(""),
            observationNode.path("output").path("error").asText(""),
            observationNode.path("metadata").path("error").asText(""),
        ).joinToString(" ").lowercase(Locale.getDefault())

        return candidates.contains("429") || candidates.contains("rate limit") || candidates.contains("throttle")
    }

    private fun isHttp429Observation(observationNode: JsonNode): Boolean {
        val statusCandidates = listOf(
            observationNode.path("statusCode").asInt(-1),
            observationNode.path("metadata").path("statusCode").asInt(-1),
            observationNode.path("output").path("statusCode").asInt(-1),
        )
        if (statusCandidates.any { it == 429 }) return true

        val raw = listOf(
            observationNode.path("statusMessage").asText(""),
            observationNode.path("output").path("error").asText(""),
            observationNode.path("metadata").path("error").asText(""),
        ).joinToString(" ")

        return raw.contains("429")
    }

    private fun parseInstant(timestamp: String): Instant {
        return try {
            Instant.parse(timestamp)
        } catch (_: Exception) {
            Instant.EPOCH
        }
    }

    private fun createAuthHeader(): String {
        val auth = "$publicKey:$secretKey"
        val encoded = Base64.getEncoder().encodeToString(auth.toByteArray(StandardCharsets.UTF_8))
        return "Basic $encoded"
    }

    private fun buildPublicApiUrl(path: String, query: Map<String, Any>): String {
        var builder = UriComponentsBuilder.fromUriString(baseUrl).path(path)
        query.forEach { (key, value) ->
            builder = builder.queryParam(key, value)
        }
        return builder.build(true).toUriString()
    }

    private fun firstNonBlank(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() } ?: ""
    }

    private fun firstNonBlankOrNull(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }
    }

    private fun formatDouble(value: Double): Double {
        return String.format(Locale.US, "%.2f", value).toDouble()
    }

    private fun formatPercent(used: Long, budget: Long): Double {
        if (budget <= 0L) return 0.0
        return formatDouble((used.toDouble() / budget.toDouble()) * 100.0)
    }
}

