package com.aiprocessingservice.dtos

data class AiInsightsDTO(
    val totalProcessedFiles: Int,
    val averageUserRating: Double,
    val totalTokensUsed: Long,
    val estimatedCostUsd: Double,
    val ragAverageRetrievalLatencyMs: Double = 0.0,
    val ragAverageLlmLatencyMs: Double = 0.0,
    val ragAverageTotalLatencyMs: Double = 0.0,
    val ragFailureRate: Double = 0.0,
    val fileProcessingModelDistribution: Map<String, Int>,
    val ragChatModelDistribution: Map<String, Int>,
    val fileProcessingRecentActivity: List<TraceSummaryDTO>,
    val ragChatRecentActivity: List<TraceSummaryDTO>,
)

data class TraceSummaryDTO(
    val traceId: String,
    val fileName: String,
    val status: String,
    val timestamp: String,
    val score: Double?,
    val uploadedByUserId: String? = null,
    val ragSources: List<TraceRagSourceDTO>? = null,
    val prompt: String? = null,
    val aiResponse: String? = null,
)

data class TraceRagSourceDTO(
    val fileName: String,
    val chunkCount: Int,
)

data class InternalTraceData(
    val traceId: String,
    val traceName: String,
    val service: String,
    val fileName: String,
    val chunkCount: Int? = null,
    val status: String,
    val timestamp: String,
    val score: Double?,
    val model: String,
    val trigger: String? = null,
    val uploadedByUserId: String? = null,
    val prompt: String? = null,
    val aiResponse: String? = null,
)
