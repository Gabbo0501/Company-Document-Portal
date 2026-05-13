package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.DocumentSource
import com.aiprocessingservice.dtos.RagQueryRequest
import com.aiprocessingservice.dtos.RagQueryResponse
import com.langfuse.client.LangfuseClient
import com.langfuse.client.resources.ingestion.requests.IngestionRequest
import com.langfuse.client.resources.ingestion.types.CreateGenerationBody
import com.langfuse.client.resources.ingestion.types.CreateGenerationEvent
import com.langfuse.client.resources.ingestion.types.IngestionEvent
import com.langfuse.client.resources.ingestion.types.IngestionUsage
import com.langfuse.client.resources.ingestion.types.TraceBody
import com.langfuse.client.resources.ingestion.types.TraceEvent
import io.micrometer.tracing.Tracer
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.stereotype.Service
import java.time.OffsetDateTime
import java.util.UUID
import com.langfuse.client.resources.commons.types.Usage as LangfuseUsage
import org.springframework.ai.chat.metadata.Usage as SpringAiUsage

@Service
class RagQueryService(
    private val vectorStore: VectorStore,
    private val chatClient: ChatClient,
    private val langfuseClient: LangfuseClient,
    private val tracer: Tracer
) {
    private val logger: Logger = LoggerFactory.getLogger(RagQueryService::class.java)

    private data class TokenUsage(
        val promptTokens: Int,
        val completionTokens: Int,
        val totalTokens: Int,
    )

    fun queryDocuments(request: RagQueryRequest): RagQueryResponse {
        logger.debug("\n\t [DEBUG] [rag_query_service][query_document] Query documents with request: \n\t{}", request)

        val span = tracer.nextSpan().name("RagQueryService.queryDocuments").start()
        try {
            tracer.withSpan(span).use {
                span.tag("rag.userId", request.userId)
                span.tag("rag.topK", request.topK.toString())
                val queryStartMs = System.currentTimeMillis()
                logger.info(
                    "\n\t[INFO] [rag_service] Processing query for user: ${request.userId}, question: ${
                        request.question.take(
                            50
                        )
                    }..."
                )

                val traceId = tracer.currentSpan()?.context()?.traceId() ?: span.context().traceId()

                if (request.filterByFileVersionIds == null) {
                    logger.info("\n\t[INFO] [rag_service] No accessible files provided for user: ${request.userId}. Skipping search.")

                    return RagQueryResponse(
                        answer = "You do not have access to any documents to answer this question.",
                        sources = emptyList(),
                        totalChunksFound = 0
                    )
                }
                val filterExpression = buildFilterExpression(request)

                logger.debug("\n\t[DEBUG] [rag_service] Filter expression: $filterExpression")

                val searchRequest = SearchRequest.query(request.question)
                    .withTopK(request.topK)
                    .let { req -> if (filterExpression != null) req.withFilterExpression(filterExpression) else req }

                val retrievalStartMs = System.currentTimeMillis()
                val similarDocs = vectorStore.similaritySearch(searchRequest)
                val retrievalLatencyMs = System.currentTimeMillis() - retrievalStartMs
                span.tag("rag.chunksFound", similarDocs.size.toString())
                span.tag("rag.retrievalLatencyMs", retrievalLatencyMs.toString())
                span.event("vector_search_completed")
                logger.info("\n\t[INFO] [rag_service] Found ${similarDocs.size} similar chunks")

                if (similarDocs.isEmpty()) {
                    createOrUpdateRagTrace(
                        traceId = traceId,
                        request = request,
                        status = "REJECTED",
                        output = mapOf(
                            "status" to "REJECTED",
                            "answer" to "I could not find any relevant documents to answer your question.",
                            "totalChunksFound" to 0,
                        ),
                        extraMetadata = mapOf(
                            "filterExpression" to filterExpression,
                            "retrievalLatencyMs" to retrievalLatencyMs,
                            "llmLatencyMs" to 0,
                            "totalLatencyMs" to (System.currentTimeMillis() - queryStartMs),
                        ),
                    )

                    return RagQueryResponse(
                        answer = "I could not find any relevant documents to answer your question. Make sure you have access to the appropriate documents.",
                        sources = emptyList(),
                        totalChunksFound = 0
                    )
                }

                val groupedByFile = similarDocs.groupBy { doc -> doc.metadata["fileVersionId"] as? String ?: "unknown" }

                val context = groupedByFile.entries.mapIndexed { index, (_, chunks) ->
                    val fileName = chunks.firstNotNullOfOrNull { it.metadata["fileName"] as? String }
                    val docLabel = fileName ?: "Document ${index + 1}"
                    val chunksContent = chunks.sortedBy { (it.metadata["chunkIndex"] as? String)?.toIntOrNull() ?: 0 }
                        .joinToString("\n\n") { it.content }
                    """
            [${docLabel}]

            $chunksContent
            """.trimIndent()
                }.joinToString("\n\n---\n\n")
                span.event("context_built")

                val ragPrompt = """
            Answer the following question using ONLY the information contained in the provided documents.
            If the documents do not contain enough information to answer, say so clearly.
            DO NOT use your general knowledge, only the provided documents.
            Cite the specific documents by name in your answer (for example: "According to document X...").
            Always answer in English.

            DOCUMENTS:
            $context

            QUESTION: ${request.question}

            ANSWER:
        """.trimIndent()

                logger.debug("\n\t[DEBUG] [rag_service] Calling LLM with context length: ${context.length} chars")

                data class LlmResult(
                    val answer: String,
                    val tokenUsage: TokenUsage?,
                    val error: String?,
                    val latencyMs: Long,
                )

                val llmStartMs = System.currentTimeMillis()
                span.event("llm_generation_started")
                val llmResult = try {
                    val chatResponse = chatClient.prompt()
                        .user(ragPrompt)
                        .call()
                        .chatResponse()

                    val aiAnswer = chatResponse?.result?.output?.content ?: "Error generating the response."
                    val llmLatency = System.currentTimeMillis() - llmStartMs
                    span.event("llm_generation_completed")
                    span.tag("rag.llmLatencyMs", llmLatency.toString())
                    LlmResult(aiAnswer, extractTokenUsage(chatResponse?.metadata?.usage), null, llmLatency)
                } catch (e: Exception) {
                    logger.error("\n\t[ERROR] [rag_service] Error calling LLM: ${e.message}", e)
                    val llmLatency = System.currentTimeMillis() - llmStartMs
                    span.event("llm_generation_failed")
                    span.error(e)
                    LlmResult(
                        "An error occurred while processing the response. Please try again later.",
                        null,
                        e.message ?: "Unknown LLM error",
                        llmLatency,
                    )
                }

                val answer = llmResult.answer
                val tokenUsage = llmResult.tokenUsage
                val llmError = llmResult.error
                val llmLatencyMs = llmResult.latencyMs

                val totalLatencyMs = System.currentTimeMillis() - queryStartMs
                val groupedSourcesForLangfuse = similarDocs.groupBy { doc ->
                    doc.metadata["fileVersionId"] as? String ?: "unknown"
                }.map { (fileVersionId, chunks) ->
                    val chunkIndexes =
                        chunks.mapNotNull { (it.metadata["chunkIndex"] as? String)?.toIntOrNull() }.distinct().sorted()
                    mapOf(
                        "fileVersionId" to fileVersionId,
                        "fileName" to (chunks.firstNotNullOfOrNull { it.metadata["fileName"] as? String }
                            ?: fileVersionId),
                        "chunkCount" to chunks.size,
                        "chunkIndexes" to chunkIndexes,
                    )
                }

                sendRagGenerationToLangfuse(
                    traceId = traceId,
                    request = request,
                    prompt = ragPrompt,
                    answer = answer,
                    chunksFound = similarDocs.size,
                    filterExpression = filterExpression,
                    retrievalLatencyMs = retrievalLatencyMs,
                    llmLatencyMs = llmLatencyMs,
                    totalLatencyMs = totalLatencyMs,
                    sourceReferences = similarDocs.map { doc ->
                        mapOf(
                            "fileVersionId" to (doc.metadata["fileVersionId"] as? String ?: "unknown"),
                            "chunkIndex" to ((doc.metadata["chunkIndex"] as? String)?.toIntOrNull() ?: -1),
                            "fileName" to (doc.metadata["fileName"] as? String),
                        )
                    },
                    groupedSourceReferences = groupedSourcesForLangfuse,
                    tokenUsage = tokenUsage,
                    error = llmError,
                )

                val sources = similarDocs.mapIndexed { index, doc ->
                    DocumentSource(
                        fileVersionId = doc.metadata["fileVersionId"] as? String ?: "unknown",
                        chunkIndex = (doc.metadata["chunkIndex"] as? String)?.toIntOrNull() ?: index,
                        content = doc.content.take(300),
                        similarity = 0.0
                    )
                }

                createOrUpdateRagTrace(
                    traceId = traceId,
                    request = request,
                    status = if (llmError == null) "COMPLETED" else "FAILED",
                    output = mapOf(
                        "status" to if (llmError == null) "COMPLETED" else "FAILED",
                        "answer" to answer,
                        "totalChunksFound" to similarDocs.size,
                        "sourcesCount" to sources.size,
                        "llmError" to llmError,
                    ),
                    extraMetadata = mapOf(
                        "filterExpression" to filterExpression,
                        "retrievedChunkCount" to similarDocs.size,
                        "retrievedDocumentCount" to groupedByFile.size,
                        "retrievalLatencyMs" to retrievalLatencyMs,
                        "llmLatencyMs" to llmLatencyMs,
                        "totalLatencyMs" to totalLatencyMs,
                    ),
                )

                logger.info("\n\t[INFO] [rag_service] Response generated successfully with ${sources.size} sources")

                return RagQueryResponse(
                    answer = answer,
                    sources = sources,
                    totalChunksFound = similarDocs.size
                )
            }
        }catch (e: Exception) {
            span.error(e)
            span.event("rag_query_failed")
            logger.error("\n\t[ERROR] [rag_service] RAG query failed: ${e.message}", e)
            throw e
        } finally {
            span.end()
        }
    }

    private fun sendRagGenerationToLangfuse(
        traceId: String,
        request: RagQueryRequest,
        prompt: String,
        answer: String,
        chunksFound: Int,
        filterExpression: String?,
        retrievalLatencyMs: Long,
        llmLatencyMs: Long,
        totalLatencyMs: Long,
        sourceReferences: List<Map<String, Any?>>,
        groupedSourceReferences: List<Map<String, Any?>>,
        tokenUsage: TokenUsage?,
        error: String?,
    ) {
        try {
            val now = OffsetDateTime.now()
            val generationId = UUID.randomUUID().toString()

            val generationBodyBuilder = CreateGenerationBody.builder()
                .id(generationId)
                .traceId(traceId)
                .name("rag-chat-generation")
                .model("nomic-embed-text")
                .startTime(now)
                .input(
                    mapOf(
                        "question" to request.question,
                        "prompt" to prompt,
                        "userName" to request.userName,
                        "topK" to request.topK,
                        "filterExpression" to filterExpression,
                        "filterByFileVersionIds" to (request.filterByFileVersionIds ?: emptyList()),
                    )
                )
                .output(
                    mapOf(
                        "answer" to answer,
                        "chunksFound" to chunksFound,
                        "sourceFileCount" to groupedSourceReferences.size,
                        "sourceFiles" to groupedSourceReferences,
                        "retrievalLatencyMs" to retrievalLatencyMs,
                        "llmLatencyMs" to llmLatencyMs,
                        "totalLatencyMs" to totalLatencyMs,
                        "sources" to sourceReferences.take(30),
                        "error" to error,
                    )
                )

            tokenUsage?.let { usageTokens ->
                val usage = LangfuseUsage.builder()
                    .input(usageTokens.promptTokens)
                    .output(usageTokens.completionTokens)
                    .total(usageTokens.totalTokens)
                    .build()
                generationBodyBuilder.usage(IngestionUsage.of(usage))
            }

            val generationEvent = CreateGenerationEvent.builder()
                .id(UUID.randomUUID().toString())
                .timestamp(now.toString())
                .body(generationBodyBuilder.build())
                .build()

            val requestBody = IngestionRequest.builder()
                .addBatch(IngestionEvent.generationCreate(generationEvent))
                .build()

            val ingestionResponse = langfuseClient.ingestion().batch(requestBody)
            if (ingestionResponse.errors.isNotEmpty()) {
                logger.warn(
                    "\n\t[WARN] [rag_service] Langfuse generation ingestion returned {} errors for trace {}: {}",
                    ingestionResponse.errors.size,
                    traceId,
                    ingestionResponse.errors
                )
            }
        } catch (e: Exception) {
            logger.warn("\n\t[WARN] [rag_service] Failed to send generation to Langfuse for trace {}: {}", traceId, e.message)
        }
    }

    private fun createOrUpdateRagTrace(
        traceId: String,
        request: RagQueryRequest,
        status: String,
        output: Any,
        extraMetadata: Map<String, Any?> = emptyMap(),
    ) {
        try {
            val traceBody = TraceBody.builder()
                .id(traceId)
                .name("rag-chat-${request.userId}")
                .input(
                    mapOf(
                        "question" to request.question,
                        "userId" to request.userId,
                        "userName" to request.userName,
                        "topK" to request.topK,
                        "filterByFileVersionIds" to (request.filterByFileVersionIds ?: emptyList()),
                    )
                )
                .output(output)
                .metadata(
                    mapOf(
                        "status" to status,
                        "service" to "rag-chat",
                        "userName" to request.userName,
                        "userId" to request.userId,
                        "department" to request.userDepartment,
                    ) + extraMetadata
                )
                .build()

            val traceEvent = TraceEvent.builder()
                .id(UUID.randomUUID().toString())
                .timestamp(OffsetDateTime.now().toString())
                .body(traceBody)
                .build()

            val requestBody = IngestionRequest.builder()
                .addBatch(IngestionEvent.traceCreate(traceEvent))
                .build()

            val ingestionResponse = langfuseClient.ingestion().batch(requestBody)
            if (ingestionResponse.errors.isNotEmpty()) {
                logger.warn(
                    "\n\t[WARN] [rag_service] Langfuse trace ingestion returned {} errors for trace {}: {}",
                    ingestionResponse.errors.size,
                    traceId,
                    ingestionResponse.errors
                )
            }
        } catch (e: Exception) {
            logger.warn("\n\t[WARN] [rag_service] Failed to create/update trace {} in Langfuse: {}", traceId, e.message)
        }
    }

    private fun extractTokenUsage(usage: SpringAiUsage?): TokenUsage? {
        if (usage == null) return null

        val prompt = usage.promptTokens?.toInt() ?: 0
        val completion = usage.generationTokens?.toInt() ?: 0
        val total = usage.totalTokens?.toInt() ?: (prompt + completion)

        if (prompt == 0 && completion == 0 && total == 0) return null

        return TokenUsage(
            promptTokens = prompt,
            completionTokens = completion,
            totalTokens = total,
        )
    }

    private fun buildFilterExpression(request: RagQueryRequest): String? {
        val conditions = mutableListOf<String>()

        request.filterByFileVersionIds?.let { ids ->
            if (ids.isNotEmpty()) {
                val fileVersionFilter = ids.joinToString(" || ") {
                    "fileVersionId == '$it'"
                }
                conditions.add("($fileVersionFilter)")
            }
        }

        return if (conditions.isNotEmpty()) {
            conditions.joinToString(" && ")
        } else {
            null
        }
    }
}