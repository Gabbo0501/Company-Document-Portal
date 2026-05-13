package com.aiprocessingservice.services

import com.aiprocessingservice.config.RetryConfig
import com.aiprocessingservice.dtos.AiMetadataRequestDTO
import com.aiprocessingservice.dtos.AiProcessingStatus
import com.aiprocessingservice.dtos.AiEventTrigger
import com.aiprocessingservice.dtos.FileUploadedEventDTO
import com.aiprocessingservice.exceptions.DownloadFailureException
import com.aiprocessingservice.models.EventType
import com.langfuse.client.LangfuseClient
import com.langfuse.client.resources.commons.types.CreateScoreValue
import com.langfuse.client.resources.ingestion.requests.IngestionRequest
import com.langfuse.client.resources.ingestion.types.IngestionEvent
import com.langfuse.client.resources.ingestion.types.TraceBody
import com.langfuse.client.resources.ingestion.types.TraceEvent
import com.langfuse.client.resources.score.types.CreateScoreRequest
import io.micrometer.tracing.Tracer
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.util.UUID
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.springframework.web.reactive.function.client.bodyToMono

@Service
class KafkaConsumerService(
    private val webClient: WebClient,
    private val documentAiService: DocumentAiService,
    private val retryConfig: RetryConfig,
    private val monitoringService: PipelineMonitoringService,
    @Value("\${fileservice.base-url:http://localhost:8081}") private val fileServiceUrl: String,
    private val embeddingAsyncService: EmbeddingAsyncService,
    private val videoProcessingService: VideoProcessingService,
    private val langfuseClient: LangfuseClient,
    private val tracer: Tracer
) {

    private val logger: Logger = LoggerFactory.getLogger(KafkaConsumerService::class.java)
    private val defaultGenerationModel = "llama-3.3-70b-versatile"

    @KafkaListener(topics = ["file-upload.completed"], groupId = "ai-processing-group", concurrency = "3")
    fun consumeFileUploadEvent(event: FileUploadedEventDTO) {
        val span = tracer.nextSpan().name("ai-processing.consumeFileUploadEvent").start()
        try {
            tracer.withSpan(span).use {
                val canonicalTraceId = resolveCanonicalTraceId(event)
                span.tag("file.id", event.fileId.toString())
                span.tag("file.name", event.filename)
                span.tag("file.contentType", event.contentType)
                span.tag("event.trigger", event.trigger.name)
                span.tag("trace.canonical", canonicalTraceId)
                logger.info(
                    "\n\t[INFO] [kafka_consumer] Received file event: trigger={}, fileId={}, filename={}, contentType={}",
                    event.trigger, event.fileId, event.filename, event.contentType
                )

                if (event.trigger == AiEventTrigger.VALIDATE) {
                    span.event("validation_event_received")
                    handleValidationEvent(event, canonicalTraceId)
                    return
                }

                if (!documentAiService.isContentTypeSupported(event.contentType, event.filename)) {
                    span.tag("ai.status", "UNSUPPORTED")
                    span.event("unsupported_content_type")
                    logger.info(
                        "\n\t[INFO] [kafka_consumer] Skipping unsupported content type: {} for file: {}",
                        event.contentType,
                        event.filename
                    )

                    monitoringService.recordEvent(
                        fileId = event.fileId,
                        fileVersionId = event.fileVersionId,
                        ownerUserId = event.ownerUserId,
                        traceId = canonicalTraceId,
                        eventType = EventType.UNSUPPORTED_TYPE,
                    )

                    val unsupportedResponse = documentAiService.createUnsupportedResponse(event.contentType)
                    sendMetadataToFileService(event.fileId.toString(), unsupportedResponse)
                    createLangfuseTrace(event, "FAILED", canonicalTraceId)
                    return
                }

                span.event("processing_started")
                monitoringService.recordEvent(
                    fileId = event.fileId,
                    fileVersionId = event.fileVersionId,
                    ownerUserId = event.ownerUserId,
                    traceId = canonicalTraceId,
                    eventType = EventType.PROCESSING_STARTED,
                )

                processWithRetry(event, canonicalTraceId)
            }
        } catch (e: Exception) {
            span.error(e)
            logger.error(
                "\n\t[ERROR] [kafka_consumer] Unhandled exception processing fileId={}: {}",
                event.fileId, e.message, e
            )
        } finally {
            span.end()
        }
    }

    private fun handleValidationEvent(event: FileUploadedEventDTO, canonicalTraceId: String) {
        val accepted = event.validationAccepted
        if (accepted == null) {
            logger.warn("\n\t[WARN] [kafka_consumer] Ignoring VALIDATE event without decision for fileId={}", event.fileId)
            return
        }

        createLangfuseTrace(event, if (accepted) "COMPLETED" else "REJECTED", canonicalTraceId)
        sendValidationScoreToLangfuse(event, accepted, canonicalTraceId)
    }

    private fun sendValidationScoreToLangfuse(event: FileUploadedEventDTO, accepted: Boolean, canonicalTraceId: String) {
        val traceId = canonicalTraceId
        val scoreComment = event.feedback ?: if (accepted) "User confirmed AI metadata" else "User rejected AI metadata"

        try {
            val scoreRequest = CreateScoreRequest.builder()
                .name("ai_metadata_user_validation")
                .value(CreateScoreValue.of(if(accepted) 1.0 else 0.0))
                .traceId(traceId)
                .comment(scoreComment)
                .metadata(
                    mapOf(
                        "fileId" to event.fileId.toString(),
                        "canonicalTraceId" to traceId,
                        "fileVersionId" to event.fileVersionId.toString(),
                        "filename" to event.filename,
                        "accepted" to accepted,
                        "actorUserId" to event.actorUserId?.toString(),
                        "trigger" to event.trigger.name,
                    )
                )
                .build()

            val scoreResponse = langfuseClient.score().create(scoreRequest)
            logger.info(
                "\n\t[INFO] [kafka_consumer] Validation score created in Langfuse: scoreId={}, traceId={}, accepted={}, fileVersionId={}",
                scoreResponse.id,
                traceId,
                accepted,
                event.fileVersionId
            )
        } catch (ex: Exception) {
            logger.warn(
                "\n\t[WARN] [kafka_consumer] Failed to create validation score in Langfuse for traceId={}, accepted={}, fileVersionId={}: {}",
                traceId,
                accepted,
                event.fileVersionId,
                ex.message
            )
        }
    }

    private fun createLangfuseTrace(event: FileUploadedEventDTO, status: String, canonicalTraceId: String) {
        val traceId = canonicalTraceId

        try {
            val traceBody = TraceBody.builder()
                .id(traceId)
                .name("ai-file-processing-${event.fileId}")
                .input(
                    mapOf(
                        "fileId" to event.fileId.toString(),
                        "canonicalTraceId" to traceId,
                        "filename" to event.filename,
                        "contentType" to event.contentType,
                        "trigger" to event.trigger.name,
                        "ownerUserId" to event.ownerUserId.toString(),
                        "ownerUsername" to event.ownerUsername,
                        "ownerDepartment" to event.ownerDepartment,
                        "actorUserId" to event.actorUserId?.toString(),
                        "actorUsername" to event.actorUsername,
                    )
                )
                .output(mapOf("status" to status))
                .metadata(
                    mapOf(
                        "canonicalTraceId" to traceId,
                        "filename" to event.filename,
                        "contentType" to event.contentType,
                        "ownerUserId" to event.ownerUserId.toString(),
                        "ownerUsername" to event.ownerUsername,
                        "ownerDepartment" to event.ownerDepartment,
                        "actorUserId" to event.actorUserId?.toString(),
                        "actorUsername" to event.actorUsername,
                        "service" to "file-processing",
                        "status" to status,
                        "trigger" to event.trigger.name,
                        "model" to defaultGenerationModel,
                    )
                )
                .build()

            val traceEvent = TraceEvent.builder()
                .id(UUID.randomUUID().toString())
                .timestamp(OffsetDateTime.now().toString())
                .body(traceBody)
                .build()

            val request = IngestionRequest.builder()
                .addBatch(IngestionEvent.traceCreate(traceEvent))
                .build()

            langfuseClient.ingestion().batch(request)

            logger.info("\n\t[INFO] [kafka_consumer] Upserted trace {} with status={}", traceId, status)
        } catch(ex: Exception) {
            logger.warn("\n\t[WARN] [kafka_consumer] Trace creation failed for file {}: {}", traceId, ex.message)
        }
    }

    private fun resolveCanonicalTraceId(event: FileUploadedEventDTO): String {
        return event.traceId?.takeIf { it.isNotBlank() }
            ?: tracer.currentSpan()?.context()?.traceId()
            ?: event.fileId.toString()
    }

    private fun processWithRetry(event: FileUploadedEventDTO, canonicalTraceId: String) {
        var lastException: Exception? = null
        var attempt = 0
        val overallStartTime = System.currentTimeMillis()

        while (attempt < retryConfig.maxAttempts) {
            attempt++
            val attemptSpan = tracer.nextSpan().name("ai-processing.attempt").start()
            val attemptStartTime = System.currentTimeMillis()

            try {
                tracer.withSpan(attemptSpan).use {
                    attemptSpan.tag("file.id", event.fileId.toString())
                    attemptSpan.tag("attempt.number", attempt.toString())
                    attemptSpan.tag("attempt.maxAttempts", retryConfig.maxAttempts.toString())
                    logger.info("[KAFKA] Attempt {}/{} for file: {}", attempt, retryConfig.maxAttempts, event.fileId)

                    val fileBytes = downloadFileBytes(event.fileId.toString())
                        ?: throw IllegalStateException("Empty file content")
                    attemptSpan.event("file_downloaded")

                    val aiResult = analyzeFileContent(event, fileBytes, canonicalTraceId)
                    attemptSpan.tag("ai.result.status", aiResult.status.name)

                    when (aiResult.status) {
                        AiProcessingStatus.COMPLETED -> {
                            attemptSpan.event("ai_analysis_completed")
                            handleSuccess(
                                event = event,
                                metadata = aiResult,
                                fileBytes = fileBytes,
                                totalDurationMs = System.currentTimeMillis() - overallStartTime,
                                canonicalTraceId = canonicalTraceId,
                            )
                            return
                        }

                        else -> {
                            throw Exception(aiResult.errorMessage ?: "AI internal failure")
                        }
                    }
                }

            } catch (ex: DownloadFailureException) {
                attemptSpan.error(ex)
                attemptSpan.tag("error.type", "download_failure")
                logger.error("[KAFKA] File download failed for {}: {}", event.fileId, ex.message)
                handleDownloadFailure(event, ex)
                return
            } catch (ex: Exception) {
                val attemptDuration = System.currentTimeMillis() - attemptStartTime
                attemptSpan.error(ex)
                attemptSpan.tag("error.type", "processing_failure")
                lastException = ex
                logger.warn("[KAFKA] Error on attempt {}: {}", attempt, ex.message ?: "Unknown error")

                monitoringService.recordEvent(
                    fileId = event.fileId,
                    fileVersionId = event.fileVersionId,
                    ownerUserId = event.ownerUserId,
                    traceId = canonicalTraceId,
                    eventType = EventType.RETRY_ATTEMPTED,
                    attemptNumber = attempt,
                    durationMs = attemptDuration,
                    errorMessage = ex.message ?: "Unknown error",
                    errorDetails = ex.stackTraceToString().take(2000)
                )

                if (attempt < retryConfig.maxAttempts) {
                    handleRetryWait(attempt)
                }
            } finally {
                attemptSpan.end()
            }
        }

        handleFinalFailure(event, lastException, canonicalTraceId)
    }

    private fun analyzeFileContent(event: FileUploadedEventDTO, bytes: ByteArray, canonicalTraceId: String): AiMetadataRequestDTO {
        return when {
            event.contentType.startsWith("image/", ignoreCase = true) -> {
                documentAiService.processImage(
                    bytes,
                    event.contentType,
                    event.filename,
                    event.fileId,
                    event.feedback,
                    event.ownerUsername,
                    canonicalTraceId,
                )
            }

            event.contentType.startsWith("video/", ignoreCase = true) -> {
                logger.info("\n\t[INFO] [video_pipeline] Starting multi-frame extraction for: {}", event.filename)

                val frames = videoProcessingService.extractMultipleFrames(bytes)

                if (frames.isNotEmpty()) {
                    logger.info(
                        "\n\t[INFO] [video_pipeline] Successfully extracted {} frames for analysis",
                        frames.size
                    )
                    documentAiService.processVideoFrames(
                        frames,
                        event.filename,
                        event.fileId,
                        event.feedback,
                        event.ownerUsername,
                        canonicalTraceId,
                    )
                } else {
                    logger.error("\n\t[ERROR] [video_pipeline] Frame extraction failed for file: {}", event.filename)
                    AiMetadataRequestDTO(
                        status = AiProcessingStatus.FAILED,
                        errorMessage = "Frame extraction failed for video: ${event.filename}"
                    )
                }
            }

            isDocx(event.contentType, event.filename) -> {
                logger.info("\n\t[INFO] [docx_pipeline] Starting DOCX text extraction for: {}", event.filename)
                val text = extractTextFromDocx(bytes)
                if (text.isBlank()) {
                    logger.warn("\n\t[WARN] [docx_pipeline] No text extracted from DOCX: {}", event.filename)
                    AiMetadataRequestDTO(
                        status = AiProcessingStatus.FAILED,
                        errorMessage = "No extractable text found in DOCX: ${event.filename}"
                    )
                } else {
                    logger.info(
                        "\n\t[INFO] [docx_pipeline] Extracted {} chars from DOCX, sending to AI",
                        text.length
                    )
                    documentAiService.processDocument(
                        text,
                        event.filename,
                        event.fileId,
                        event.feedback,
                        event.ownerUsername,
                        canonicalTraceId,
                    )
                }
            }

            else -> {
                val text = extractText(event, bytes)
                if (text.isNullOrBlank()) {
                    logger.warn(
                        "\n\t[WARN] [text_extraction] Extraction failed or unsupported type: {}",
                        event.contentType
                    )
                    AiMetadataRequestDTO(
                        status = AiProcessingStatus.FAILED,
                        errorMessage = "Text extraction failed or unsupported content type: ${event.contentType}"
                    )
                } else {
                    documentAiService.processDocument(
                        text,
                        event.filename,
                        event.fileId,
                        event.feedback,
                        event.ownerUsername,
                        canonicalTraceId,
                    )
                }
            }
        }
    }

    private fun extractText(event: FileUploadedEventDTO, bytes: ByteArray): String? {
        return try {
            if (event.contentType.contains("pdf", ignoreCase = true)) {
                extractTextFromPdf(bytes)
            } else {
                String(bytes, StandardCharsets.UTF_8)
            }
        } catch (e: Exception) {
            logger.error("[EXTRACT] Failed for {}: {}", event.filename, e.message, e)
            null
        }
    }

    private fun handleSuccess(
        event: FileUploadedEventDTO,
        metadata: AiMetadataRequestDTO,
        fileBytes: ByteArray,
        totalDurationMs: Long,
        canonicalTraceId: String,
    ) {
        createLangfuseTrace(event, "COMPLETED", canonicalTraceId)
        sendMetadataToFileService(event.fileId.toString(), metadata)

        monitoringService.recordEvent(
            fileId = event.fileId,
            fileVersionId = event.fileVersionId,
            ownerUserId = event.ownerUserId,
            traceId = canonicalTraceId,
            eventType = EventType.PROCESSING_COMPLETED,
            durationMs = totalDurationMs,
        )

        // Preparo il testo qui, nel thread Kafka, prima di passare tutto all'async
        // (fileBytes non deve essere acceduto da thread diversi)
        val isVisualContent = event.contentType.startsWith("image/") || event.contentType.startsWith("video/")
        val textToVectorize = if (isVisualContent) {
            metadata.summary ?: ""
        } else {
            extractText(event, fileBytes) ?: ""
        }

        // Dispatch asincrono: il thread Kafka torna libero immediatamente
        // L'embedding (potenzialmente ~5min per file grandi) gira su embeddingExecutor
        embeddingAsyncService.processAsync(
            fileVersionId = event.fileVersionId,
            text = textToVectorize,
            ownerId = event.ownerUserId,
            sensitivity = metadata.sensitivity?.name ?: "INTERNAL",
            fileName = event.filename
        )

        logger.info("[SUCCESS] Metadata sent, embedding dispatched async for {}", event.fileId)
    }

    private fun handleRetryWait(attempt: Int) {
        if (attempt < retryConfig.maxAttempts) {
            val delay = retryConfig.calculateDelay(attempt)
            logger.info("[RETRY] Waiting {}ms before next attempt", delay)
            Thread.sleep(delay)
        }
    }

    private fun handleFinalFailure(event: FileUploadedEventDTO, ex: Exception?, canonicalTraceId: String) {
        logger.error("[FATAL] Max retries exhausted for {}", event.fileId)

        monitoringService.recordEvent(
            fileId = event.fileId,
            fileVersionId = event.fileVersionId,
            ownerUserId = event.ownerUserId,
            traceId = canonicalTraceId,
            eventType = EventType.RETRY_EXHAUSTED,
            attemptNumber = retryConfig.maxAttempts,
            errorMessage = "Failed after ${retryConfig.maxAttempts} attempts. Last error: ${ex?.message?.take(200)}"
        )

        createLangfuseTrace(event, "FAILED", canonicalTraceId)
        val failedResponse = AiMetadataRequestDTO(
            status = AiProcessingStatus.FAILED,
            errorMessage = "Failed after ${retryConfig.maxAttempts} attempts. Last error: ${ex?.message?.take(200)}"
        )
        sendMetadataToFileService(event.fileId.toString(), failedResponse)
    }

    private fun handleDownloadFailure(event: FileUploadedEventDTO, ex: DownloadFailureException) {
        val canonicalTraceId = resolveCanonicalTraceId(event)
        monitoringService.recordEvent(
            fileId = event.fileId,
            fileVersionId = event.fileVersionId,
            ownerUserId = event.ownerUserId,
            traceId = canonicalTraceId,
            eventType = EventType.DOWNLOAD_FAILED,
            errorMessage = ex.message?.take(500) ?: "File download failed",
            errorDetails = ex.stackTraceToString().take(2000),
        )

        createLangfuseTrace(event, "FAILED", canonicalTraceId)
        sendMetadataToFileService(
            event.fileId.toString(),
            AiMetadataRequestDTO(
                status = AiProcessingStatus.FAILED,
                errorMessage = ex.message?.take(500) ?: "File download failed"
            )
        )
    }

    private fun downloadFileBytes(fileId: String): ByteArray? {
        val downloadUrl = "$fileServiceUrl/api/files/$fileId/download"
        return try {
            webClient.mutate()
                .codecs { it.defaultCodecs().maxInMemorySize(10 * 1024 * 1024 * 1024) }
                .build()
                .get()
                .uri(downloadUrl)
                .retrieve()
                .bodyToMono<ByteArray>()
                .block()
                ?: throw DownloadFailureException("Downloaded empty content for fileId=$fileId")
        } catch (ex: DownloadFailureException) {
            throw ex
        } catch (ex: Exception) {
            throw DownloadFailureException("Failed to download fileId=$fileId from FileService", ex)
        }
    }

    private fun extractTextFromPdf(bytes: ByteArray): String {
        logger.info("[PDF] Loading PDF with PDFBox...")
        return Loader.loadPDF(bytes).use { document ->
            val stripper = PDFTextStripper()
            stripper.getText(document)
        }
    }

    private fun extractTextFromDocx(bytes: ByteArray): String {
        return XWPFDocument(bytes.inputStream()).use { doc ->
            buildString {
                doc.paragraphs.forEach { para ->
                    val text = para.text.trim()
                    if (text.isNotEmpty()) appendLine(text)
                }

                doc.tables.forEach { table ->
                    table.rows.forEach { row ->
                        row.tableCells.forEach { cell ->
                            val text = cell.text.trim()
                            if (text.isNotEmpty()) append("$text\t")
                        }
                        appendLine()
                    }
                }
            }
        }
    }

    private fun isDocx(contentType: String, filename: String): Boolean {
        val normalized = contentType.lowercase().split(";").first().trim()
        return normalized == "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                || normalized == "application/msword"
                || filename.endsWith(".docx", ignoreCase = true)
                || filename.endsWith(".doc", ignoreCase = true)
    }

    private fun sendMetadataToFileService(fileId: String, metadata: AiMetadataRequestDTO) {
        val metadataUrl = "$fileServiceUrl/api/files/$fileId/ai-metadata"
        logger.info("\n\t[INFO] [kafka_consumer] Sending AI metadata to FileService: {}", metadataUrl)

        try {
            val response = webClient
                .post()
                .uri(metadataUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(metadata)
                .retrieve()
                .bodyToMono<String>()
                .onErrorResume { error ->
                    logger.error(
                        "\n\t[ERROR] [kafka_consumer] Failed to send metadata to FileService: {}",
                        error.message
                    )
                    Mono.empty()
                }
                .block()

            if (response != null) {
                logger.info(
                    "\n\t[INFO] [kafka_consumer] Successfully sent AI metadata to FileService for file: {}",
                    fileId
                )
            }
        } catch (ex: Exception) {
            logger.error("\n\t[ERROR] [kafka_consumer] Exception while sending metadata to FileService", ex)
            throw ex
        }
    }
}