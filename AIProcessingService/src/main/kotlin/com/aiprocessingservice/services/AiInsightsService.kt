package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.AiInsightsDTO
import com.aiprocessingservice.dtos.InternalTraceData
import com.aiprocessingservice.dtos.TraceRagSourceDTO
import com.aiprocessingservice.dtos.TraceSummaryDTO
import com.fasterxml.jackson.databind.JsonNode
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import org.springframework.web.util.UriComponentsBuilder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import java.util.Locale

@Service
class AiInsightsService(
    @Qualifier("plainWebClient") private val webClient: WebClient,
    @Value("\${langfuse.public-key}") private val publicKey: String,
    @Value("\${langfuse.secret-key}") private val secretKey: String,
    @Value("\${langfuse.base-url}") private val baseUrl: String,
    @Value("\${ai-governance.avg-1k-tokens-cost}") private val aiTokensCost: Double,
) {

    companion object {
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 25
        private const val VALIDATION_SCORE_NAME = "ai_metadata_user_validation"
        private const val UNKNOWN_MODEL = "unknown"
        private const val CATEGORY_FILE_PROCESSING = "file-processing"
        private const val CATEGORY_RAG_CHAT = "rag-chat"
    }

    private data class GenerationMetrics(
        val totalTokensByTraceId: Map<String, Long>,
        val modelByTraceId: Map<String, String>,
        val ragSourcesByTraceId: Map<String, List<TraceRagSourceDTO>>,
        val retrievalLatencyMsByTraceId: Map<String, Double>,
        val llmLatencyMsByTraceId: Map<String, Double>,
        val totalLatencyMsByTraceId: Map<String, Double>,
        val promptByTraceId: Map<String, String>,
        val aiResponseByTraceId: Map<String, String>,
    )

    private val logger = LoggerFactory.getLogger(javaClass)

    @Transactional(readOnly = true)
    fun getGlobalInsights(since: Instant? = null): AiInsightsDTO {
        val traces = fetchTracesFromLangfuse()
            .filter { trace ->
                since == null || parseInstant(trace.timestamp) >= since
            }
        if (traces.isEmpty()) {
            return AiInsightsDTO(
                totalProcessedFiles = 0,
                averageUserRating = 0.0,
                totalTokensUsed = 0,
                estimatedCostUsd = 0.0,
                ragAverageRetrievalLatencyMs = 0.0,
                ragAverageLlmLatencyMs = 0.0,
                ragAverageTotalLatencyMs = 0.0,
                ragFailureRate = 0.0,
                fileProcessingModelDistribution = emptyMap(),
                ragChatModelDistribution = emptyMap(),
                fileProcessingRecentActivity = emptyList(),
                ragChatRecentActivity = emptyList(),
            )
        }

        val traceIds = traces.map { it.traceId }.toSet()
        val generationMetrics = fetchGenerationMetrics(traceIds)
        val scoreByTraceId = if (traces.all { it.score == null }) fetchValidationScoresByTrace(traceIds) else emptyMap()

        val enrichedTraces = traces.map { trace ->
            val resolvedScore = trace.score ?: scoreByTraceId[trace.traceId]
            val resolvedModel = if (trace.model.equals(UNKNOWN_MODEL, ignoreCase = true)) {
                generationMetrics.modelByTraceId[trace.traceId] ?: trace.model
            } else {
                trace.model
            }

            trace.copy(
                score = resolvedScore,
                model = resolvedModel,
                prompt = generationMetrics.promptByTraceId[trace.traceId] ?: trace.prompt,
                aiResponse = generationMetrics.aiResponseByTraceId[trace.traceId] ?: trace.aiResponse,
            )
        }

        val totalTokensUsed = generationMetrics.totalTokensByTraceId.values.sum()
        val averageUserRating = enrichedTraces.mapNotNull { it.score }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?: 0.0

        val fileProcessingTraces = enrichedTraces.filter {
            classifyTrace(it) == CATEGORY_FILE_PROCESSING && !isValidationOnlyTrace(it)
        }
        val ragChatTraces = enrichedTraces.filter { classifyTrace(it) == CATEGORY_RAG_CHAT }
        val ragTraceIds = ragChatTraces.map { it.traceId }.toSet()

        val ragAverageRetrievalLatencyMs = averageByTraceIds(generationMetrics.retrievalLatencyMsByTraceId, ragTraceIds)
        val ragAverageLlmLatencyMs = averageByTraceIds(generationMetrics.llmLatencyMsByTraceId, ragTraceIds)
        val ragAverageTotalLatencyMs = averageByTraceIds(generationMetrics.totalLatencyMsByTraceId, ragTraceIds)
        val ragFailureRate = if (ragChatTraces.isEmpty()) {
            0.0
        } else {
            ragChatTraces.count { it.status.equals("FAILED", ignoreCase = true) || it.status.equals("REJECTED", ignoreCase = true) }
                .toDouble() / ragChatTraces.size.toDouble()
        }

        return AiInsightsDTO(
            totalProcessedFiles = fileProcessingTraces.size,
            averageUserRating = averageUserRating,
            totalTokensUsed = totalTokensUsed,
            estimatedCostUsd = estimateCostUsd(totalTokensUsed),
            ragAverageRetrievalLatencyMs = formatDouble(ragAverageRetrievalLatencyMs),
            ragAverageLlmLatencyMs = formatDouble(ragAverageLlmLatencyMs),
            ragAverageTotalLatencyMs = formatDouble(ragAverageTotalLatencyMs),
            ragFailureRate = formatDouble(ragFailureRate),
            fileProcessingModelDistribution = fileProcessingTraces.groupingBy { it.model }.eachCount().toSortedMap(),
            ragChatModelDistribution = ragChatTraces.groupingBy { it.model }.eachCount().toSortedMap(),
            fileProcessingRecentActivity = fileProcessingTraces
                .sortedByDescending { parseInstant(it.timestamp) }
                .take(10)
                .map {
                    TraceSummaryDTO(
                        traceId = it.traceId,
                        fileName = it.fileName,
                        status = it.status,
                        timestamp = it.timestamp,
                        score = it.score,
                        uploadedByUserId = it.uploadedByUserId,
                        prompt = it.prompt,
                        aiResponse = it.aiResponse,
                    )
                },
            ragChatRecentActivity = ragChatTraces
                .sortedByDescending { parseInstant(it.timestamp) }
                .take(10)
                .mapIndexed { index, trace ->
                    val ragLabel = trace.chunkCount?.let { "#${index + 1} (${it} chunks)" } ?: "#${index + 1}"
                    TraceSummaryDTO(
                        traceId = trace.traceId,
                        fileName = ragLabel,
                        status = trace.status,
                        timestamp = trace.timestamp,
                        score = trace.score,
                        uploadedByUserId = trace.uploadedByUserId,
                        ragSources = generationMetrics.ragSourcesByTraceId[trace.traceId] ?: emptyList(),
                        prompt = trace.prompt,
                        aiResponse = trace.aiResponse,
                    )
                },
        )
    }

    private fun fetchTracesFromLangfuse(): List<InternalTraceData> {
        return try {
            fetchPaginated("/api/public/traces", mapOf("limit" to PAGE_SIZE))
                .map { traceNode ->
                    val metadataNode = traceNode.path("metadata")

                    InternalTraceData(
                        traceId = traceNode.path("id").asText(""),
                        traceName = traceNode.path("name").asText(""),
                        service = firstNonBlank(
                            metadataNode.path("service").asText(null),
                            "",
                        ),
                        fileName = firstNonBlank(
                            metadataNode.path("filename").asText(null),
                            metadataNode.path("fileName").asText(null),
                            "Unknown",
                        ),
                        chunkCount = extractChunkCount(traceNode),
                        status = firstNonBlank(
                            normalizeStatus(metadataNode.path("status").asText(null), metadataNode.path("validationAccepted")),
                            normalizeStatus(traceNode.path("output").path("status").asText(null), traceNode.path("output").path("validationAccepted")),
                            "COMPLETED",
                        ),
                        timestamp = traceNode.path("timestamp").asText(""),
                        score = extractValidationScore(traceNode.path("scores")),
                        model = firstNonBlank(
                            metadataNode.path("model").asText(null),
                            metadataNode.path("modelName").asText(null),
                            metadataNode.path("llm_model").asText(null),
                            UNKNOWN_MODEL,
                        ),
                        trigger = firstNonBlankOrNull(
                            metadataNode.path("trigger").asText(null),
                            traceNode.path("input").path("trigger").asText(null),
                        ),
                        uploadedByUserId = firstNonBlankOrNull(
                            metadataNode.path("ownerUsername").asText(null),
                            metadataNode.path("actorUsername").asText(null),
                            metadataNode.path("userName").asText(null),
                            metadataNode.path("ownerUserId").asText(null),
                            metadataNode.path("actorUserId").asText(null),
                            metadataNode.path("userId").asText(null),
                        ),
                        prompt = extractPromptFromInput(traceNode.path("input")),
                        aiResponse = extractResponseFromOutput(traceNode.path("output")),
                    )
                }
                .filter { it.traceId.isNotBlank() }
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [ai_insights_service] Error fetching Langfuse traces", e)
            emptyList()
        }
    }

    private fun fetchGenerationMetrics(traceIds: Set<String>): GenerationMetrics {
        if (traceIds.isEmpty()) return GenerationMetrics(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap())

        return try {
            val tokenAccumulator = mutableMapOf<String, Long>()
            val modelByTraceId = mutableMapOf<String, String>()
            val ragSourceAccumulator = mutableMapOf<String, MutableMap<String, Int>>()
            val retrievalLatencyAccumulator = mutableMapOf<String, MutableList<Double>>()
            val llmLatencyAccumulator = mutableMapOf<String, MutableList<Double>>()
            val totalLatencyAccumulator = mutableMapOf<String, MutableList<Double>>()
            val promptByTraceId = mutableMapOf<String, String>()
            val aiResponseByTraceId = mutableMapOf<String, String>()

            fetchPaginated(
                "/api/public/observations",
                mapOf("limit" to PAGE_SIZE, "type" to "GENERATION"),
            )
                .asSequence()
                .filter { node ->
                    val traceId = node.path("traceId").asText("")
                    traceId in traceIds
                }
                .forEach { observation ->
                    val traceId = observation.path("traceId").asText("")
                    if (traceId.isBlank()) return@forEach

                    val tokens = extractTokenCount(observation)
                    tokenAccumulator[traceId] = (tokenAccumulator[traceId] ?: 0L) + tokens

                    val model = firstNonBlankOrNull(
                        observation.path("model").asText(null),
                        observation.path("modelName").asText(null),
                        observation.path("metadata").path("model").asText(null),
                    )
                    if (!model.isNullOrBlank() && !modelByTraceId.containsKey(traceId)) {
                        modelByTraceId[traceId] = model
                    }

                    val sourceCounts = extractRagSourceCounts(observation)
                    if (sourceCounts.isNotEmpty()) {
                        val traceSourceCounts = ragSourceAccumulator.getOrPut(traceId) { mutableMapOf() }
                        sourceCounts.forEach { (sourceName, count) ->
                            traceSourceCounts[sourceName] = (traceSourceCounts[sourceName] ?: 0) + count
                        }
                    }

                    if (!promptByTraceId.containsKey(traceId)) {
                        extractPromptFromInput(observation.path("input"))?.let { promptByTraceId[traceId] = it }
                    }
                    if (!aiResponseByTraceId.containsKey(traceId)) {
                        extractResponseFromOutput(observation.path("output"))?.let { aiResponseByTraceId[traceId] = it }
                    }

                    extractLatency(observation, "retrievalLatencyMs")?.let {
                        retrievalLatencyAccumulator.getOrPut(traceId) { mutableListOf() }.add(it)
                    }
                    extractLatency(observation, "llmLatencyMs")?.let {
                        llmLatencyAccumulator.getOrPut(traceId) { mutableListOf() }.add(it)
                    }
                    extractLatency(observation, "totalLatencyMs")?.let {
                        totalLatencyAccumulator.getOrPut(traceId) { mutableListOf() }.add(it)
                    }
                }

            val ragSourcesByTraceId = ragSourceAccumulator.mapValues { (_, sourceMap) ->
                sourceMap.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .map { TraceRagSourceDTO(fileName = it.key, chunkCount = it.value) }
            }

            GenerationMetrics(
                totalTokensByTraceId = tokenAccumulator,
                modelByTraceId = modelByTraceId,
                ragSourcesByTraceId = ragSourcesByTraceId,
                retrievalLatencyMsByTraceId = retrievalLatencyAccumulator.mapValues { (_, values) -> values.average() },
                llmLatencyMsByTraceId = llmLatencyAccumulator.mapValues { (_, values) -> values.average() },
                totalLatencyMsByTraceId = totalLatencyAccumulator.mapValues { (_, values) -> values.average() },
                promptByTraceId = promptByTraceId,
                aiResponseByTraceId = aiResponseByTraceId,
            )
        } catch (e: Exception) {
            logger.warn("\n\t[WARN] [ai_insights_service] Failed to fetch generation metrics: {}", e.message)
            GenerationMetrics(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        }
    }

    private fun extractPromptFromInput(inputNode: JsonNode): String? {
        if (!inputNode.isObject) return null

        val promptNodeCandidates = listOf(
            inputNode.path("prompt"),
            inputNode.path("question"),
            inputNode.path("prompts").path("user"),
            inputNode.path("prompts").path("system"),
        )

        return promptNodeCandidates
            .asSequence()
            .mapNotNull { nodeToDisplayText(it) }
            .firstOrNull()
    }

    private fun extractResponseFromOutput(outputNode: JsonNode): String? {
        if (!outputNode.isObject) return nodeToDisplayText(outputNode)

        val answer = nodeToDisplayText(outputNode.path("answer"))
        if (!answer.isNullOrBlank()) return answer

        if (outputNode.hasNonNull("summary") || outputNode.hasNonNull("tags") || outputNode.hasNonNull("sensitivity")) {
            return nodeToDisplayText(outputNode)
        }

        val responseNodeCandidates = listOf(
            outputNode.path("error"),
            outputNode.path("status"),
        )

        val firstCandidate = responseNodeCandidates
            .asSequence()
            .mapNotNull { nodeToDisplayText(it) }
            .firstOrNull()

        return firstCandidate ?: nodeToDisplayText(outputNode)
    }

    private fun nodeToDisplayText(node: JsonNode): String? {
        if (node.isMissingNode || node.isNull) return null
        return when {
            node.isTextual -> node.asText().takeIf { it.isNotBlank() }
            node.isNumber || node.isBoolean -> node.asText()
            node.isObject || node.isArray -> node.toPrettyString().takeIf { it.isNotBlank() && it != "{}" && it != "[]" }
            else -> null
        }
    }

    private fun extractRagSourceCounts(observationNode: JsonNode): Map<String, Int> {
        val sources = observationNode.path("output").path("sources")
        if (!sources.isArray || sources.isEmpty) return emptyMap()

        val counts = mutableMapOf<String, Int>()
        sources.forEach { sourceNode ->
            if (!sourceNode.isObject) return@forEach
            val sourceName = firstNonBlankOrNull(
                sourceNode.path("fileName").asText(null),
                sourceNode.path("fileVersionId").asText(null),
                "Unknown file",
            ) ?: "Unknown file"
            counts[sourceName] = (counts[sourceName] ?: 0) + 1
        }
        return counts
    }

    private fun extractLatency(observationNode: JsonNode, field: String): Double? {
        return extractDouble(observationNode.path("output").path(field))
            ?: extractDouble(observationNode.path("metadata").path(field))
    }

    private fun averageByTraceIds(valuesByTraceId: Map<String, Double>, traceIds: Set<String>): Double {
        val values = traceIds.mapNotNull { valuesByTraceId[it] }
        if (values.isEmpty()) return 0.0
        return values.average()
    }

    private fun formatDouble(value: Double): Double {
        return String.format(Locale.US, "%.2f", value).toDouble()
    }

    private fun fetchValidationScoresByTrace(traceIds: Set<String>): Map<String, Double> {
        if (traceIds.isEmpty()) return emptyMap()

        return try {
            val scores = mutableMapOf<String, Double>()

            fetchPaginated(
                "/api/public/scores",
                mapOf("limit" to PAGE_SIZE, "name" to VALIDATION_SCORE_NAME),
            )
                .forEach { scoreNode ->
                    val traceId = firstNonBlankOrNull(
                        scoreNode.path("traceId").asText(null),
                        scoreNode.path("trace_id").asText(null),
                    ) ?: return@forEach

                    if (traceId !in traceIds || scores.containsKey(traceId)) {
                        return@forEach
                    }

                    val value = extractDouble(scoreNode.path("value")) ?: return@forEach
                    scores[traceId] = value
                }

            scores
        } catch (e: Exception) {
            logger.warn("\n\t[WARN] [ai_insights_service] Failed to fetch validation scores from Langfuse: {}", e.message)
            emptyMap()
        }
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

    private fun extractValidationScore(scoresNode: JsonNode): Double? {
        if (!scoresNode.isArray) return null

        scoresNode.forEach { scoreNode ->
            if (scoreNode.path("name").asText("") == VALIDATION_SCORE_NAME) {
                return extractDouble(scoreNode.path("value"))
            }
        }

        return null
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

    private fun extractDouble(node: JsonNode): Double? {
        return when {
            node.isNumber -> node.asDouble()
            node.isTextual -> node.asText().toDoubleOrNull()
            node.isObject -> {
                when {
                    node.has("value") -> extractDouble(node.path("value"))
                    node.has("numeric") -> extractDouble(node.path("numeric"))
                    node.has("score") -> extractDouble(node.path("score"))
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun estimateCostUsd(totalTokens: Long): Double {
        val estimated = (totalTokens.toDouble() / 1000.0) * aiTokensCost
        return String.format(Locale.US, "%.6f", estimated).toDouble()
    }

    private fun parseInstant(timestamp: String): Instant {
        return try {
            Instant.parse(timestamp)
        } catch (_: Exception) {
            Instant.EPOCH
        }
    }

    private fun classifyTrace(trace: InternalTraceData): String {
        val service = trace.service.lowercase(Locale.getDefault())
        val name = trace.traceName.lowercase(Locale.getDefault())
        return when {
            service.contains("rag") || name.startsWith("rag-chat") -> CATEGORY_RAG_CHAT
            service.contains("file") || name.startsWith("ai-file-processing") -> CATEGORY_FILE_PROCESSING
            else -> CATEGORY_FILE_PROCESSING
        }
    }

    private fun isValidationOnlyTrace(trace: InternalTraceData): Boolean {
        if (trace.trigger.equals("VALIDATE", ignoreCase = true)) return true

        val response = trace.aiResponse?.trim()?.uppercase(Locale.getDefault())
        return trace.prompt.isNullOrBlank() && response in setOf("ACCEPTED", "ACCEPT", "REFUSED", "REFUSE")
    }

    private fun firstNonBlank(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() } ?: ""
    }

    private fun firstNonBlankOrNull(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }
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

    private fun extractChunkCount(traceNode: JsonNode): Int? {
        val output = traceNode.path("output")
        if (output.isObject) {
            val totalChunksFound = output.path("totalChunksFound")
            if (totalChunksFound.isInt || totalChunksFound.isLong) return totalChunksFound.asInt()
        }

        val metadata = traceNode.path("metadata")
        val retrievedChunkCount = metadata.path("retrievedChunkCount")
        if (retrievedChunkCount.isInt || retrievedChunkCount.isLong) return retrievedChunkCount.asInt()

        return null
    }

    private fun normalizeStatus(rawStatus: String?, validationNode: JsonNode): String? {
        val status = rawStatus?.trim()?.uppercase(Locale.getDefault()) ?: return null
        return when (status) {
            "RECEIVED", "PROCESSING" -> "COMPLETED"
            "NO_CONTEXT" -> "REJECTED"
            else -> {
                if (status == "VALIDATED" && validationNode.isBoolean && !validationNode.asBoolean()) {
                    "REJECTED"
                } else {
                    status
                }
            }
        }
    }
}
