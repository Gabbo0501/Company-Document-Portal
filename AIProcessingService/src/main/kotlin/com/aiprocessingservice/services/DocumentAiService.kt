package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.AiMetadata
import com.aiprocessingservice.dtos.AiMetadataRequestDTO
import com.aiprocessingservice.dtos.AiProcessingStatus
import com.aiprocessingservice.dtos.SensitivityLevel
import com.langfuse.client.LangfuseClient
import com.langfuse.client.resources.ingestion.requests.IngestionRequest
import com.langfuse.client.resources.ingestion.types.CreateGenerationBody
import com.langfuse.client.resources.ingestion.types.CreateGenerationEvent
import com.langfuse.client.resources.ingestion.types.IngestionEvent
import com.langfuse.client.resources.ingestion.types.IngestionUsage
import io.micrometer.tracing.Tracer
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.client.responseEntity
import org.springframework.ai.model.Media
import org.springframework.ai.openai.OpenAiChatOptions
import org.springframework.core.io.ByteArrayResource
import org.springframework.stereotype.Service
import org.springframework.util.MimeTypeUtils
import java.time.OffsetDateTime
import java.util.*
import com.langfuse.client.resources.commons.types.Usage as LangfuseUsage
import org.springframework.ai.chat.metadata.Usage as SpringAiUsage

@Service
class DocumentAiService(
    private val chatClient: ChatClient,
    private val langfuseClient: LangfuseClient,
    private val tracer: Tracer
) {
    private val logger: Logger = LoggerFactory.getLogger(DocumentAiService::class.java)

    private data class TokenUsage(
        val promptTokens: Int,
        val completionTokens: Int,
        val totalTokens: Int,
    )

    companion object {
        // Expanded list of supported text-based MIME types
        private val SUPPORTED_TYPES = listOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "video/mp4",
            "video/webm",
            "video/quicktime",
            "video/x-msvideo",
            // Standard text types
            "text/plain",
            "text/html",
            "text/css",
            "text/javascript",
            "text/xml",
            "text/csv",
            "text/markdown",
            "text/yaml",
            "text/x-yaml",
            // Application types that are text-based
            "application/json",
            "application/xml",
            "application/javascript",
            "application/x-javascript",
            "application/typescript",
            "application/x-typescript",
            "application/pdf",
            // Programming languages
            "text/x-java",
            "text/x-java-source",
            "text/x-kotlin",
            "text/x-python",
            "text/x-c",
            "text/x-c++",
            "text/x-csharp",
            "text/x-go",
            "text/x-rust",
            "text/x-ruby",
            "text/x-php",
            "text/x-shellscript",
            "text/x-sh",
            "text/x-sql",
            "text/x-scala",
            "text/x-swift",
            "text/x-perl",
            "text/x-lua",
            "text/x-r",
            // Web/Frontend
            "text/jsx",
            "text/tsx",
            "application/x-httpd-php",
            "text/x-sass",
            "text/x-scss",
            "text/x-less",
            // Config files
            "application/x-yaml",
            "application/toml",
            "application/x-toml",
            "text/x-properties",
            "text/x-ini",
            // Documentation
            "text/x-rst",
            "text/x-tex",
            "text/x-latex",
            "application/x-tex",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", // .docx
            "application/msword",
        )

        // File extensions that indicate text-based content (when MIME type is generic)
        private val TEXT_FILE_EXTENSIONS = setOf(
            // Programming languages
            "java", "kt", "kts", "py", "js", "ts", "jsx", "tsx", "c", "cpp", "cc", "h", "hpp",
            "cs", "go", "rs", "rb", "php", "sh", "bash", "zsh", "sql", "scala", "swift",
            "pl", "pm", "lua", "r", "groovy", "gradle",
            // Web
            "html", "htm", "css", "scss", "sass", "less", "vue", "svelte",
            // Config/Data
            "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "env",
            // Documentation
            "txt", "md", "markdown", "rst", "tex", "adoc", "asciidoc",
            // Other text
            "csv", "log", "gitignore", "dockerignore", "editorconfig",
            "makefile", "cmake", "dockerfile",
            "docx", "doc",
        )

        private const val SYSTEM_PROMPT =
            """You are a document analysis assistant specialized in extracting metadata from text documents.
               Your task is to analyze documents and return structured JSON output.
               Always respond with valid JSON only, no additional text or markdown formatting.
               Be concise but accurate in your analysis."""

        private const val USER_PROMPT_TEMPLATE =
            """Analyze the following document and return a JSON object with these exact fields:
               - "summary": a concise 3-6 sentence summary capturing the main points
               - "tags": an array of 5-10 relevant keywords/tags as strings
               - "sensitivity": choose exactly one of: "PUBLIC", "INTERNAL", "CONFIDENTIAL", "HIGHLY_CONFIDENTIAL"
                
               Sensitivity classification guidelines:
               - PUBLIC: General information, marketing materials, public announcements
               - INTERNAL: Internal communications, standard business documents
               - CONFIDENTIAL: Business strategies, financial data, employee information
               - HIGHLY_CONFIDENTIAL: Trade secrets, legal matters, security credentials, personal data (PII)

               Document content:
               ---
               {documentContent}
               ---
                
               Respond with only the JSON object, no additional text."""

        private const val SYSTEM_PROMPT_IMAGE =
            "You are a document analysis assistant specialized in analyzing images and extracting text from them."

        private const val USER_PROMPT_IMAGE =
            "Analyze this image. If it contains text, read it and summarize it. " +
                "Return a JSON object with 'summary', 'tags' (array), and 'sensitivity' " +
                "(PUBLIC, INTERNAL, CONFIDENTIAL, or HIGHLY_CONFIDENTIAL)."

        private const val SYSTEM_PROMPT_VIDEO =
            "You are an expert video analysis assistant. You will be provided with sequential frames from a video. " +
                "Your task is to describe the overall action and evolution of the scene."

        private const val USER_PROMPT_VIDEO_TEMPLATE =
            "These are sequential frames extracted from the video '{filename}'. " +
                "Analyze them all to understand how the action evolves over time. " +
                "Return a JSON object with 'summary', 'tags' (array), and 'sensitivity' " +
                "(PUBLIC, INTERNAL, CONFIDENTIAL, or HIGHLY_CONFIDENTIAL)."
    }

    private fun resolveDocumentUserPrompt(documentContent: String): String {
        // Escape curly braces to prevent Spring AI template processing from failing
        // when document content contains patterns like {variable}
        val escapedContent = documentContent
            .replace("{", "\\{")
            .replace("}", "\\}")
        return USER_PROMPT_TEMPLATE.replace("{documentContent}", escapedContent)
    }

    private fun resolveVideoUserPrompt(filename: String): String {
        return USER_PROMPT_VIDEO_TEMPLATE.replace("{filename}", filename)
    }

    private fun applyUserFeedback(prompt: String, userFeedback: String?): String {
        if (userFeedback.isNullOrBlank()) {
            return prompt
        }
        return "$prompt\n\nUser feedback for correction:\n${userFeedback.trim()}"
    }

    private fun sendGenerationToLangfuse(traceId: String, input: Any, output: Any, tokenUsage: TokenUsage? = null) {
        try {
            val now = OffsetDateTime.now()
            val generationId = UUID.randomUUID().toString()

            val generationBodyBuilder = CreateGenerationBody.builder()
                .id(generationId)
                .name("metadata-extraction")
                .model("llama-3.3-70b-versatile")
                .traceId(traceId)
                .startTime(now)
                .input(input)
                .output(output)

            tokenUsage?.let { usageTokens: TokenUsage ->
                val usage = LangfuseUsage.builder()
                    .input(usageTokens.promptTokens)
                    .output(usageTokens.completionTokens)
                    .total(usageTokens.totalTokens)
                    .build()
                generationBodyBuilder.usage(IngestionUsage.of(usage))
            }

            val generationBody = generationBodyBuilder.build()

            val generationEvent = CreateGenerationEvent.builder()
                .id(UUID.randomUUID().toString())
                .timestamp(now.toString())
                .body(generationBody)
                .build()

            val request = IngestionRequest.builder()
                .addBatch(IngestionEvent.generationCreate(generationEvent))
                .build()

            val ingestionResponse = langfuseClient.ingestion().batch(request)
            if(ingestionResponse.errors.isNotEmpty()) {
                logger.warn(
                    "\n\t[WARN] [document_ai_service] Langfuse ingestion returned {} errors for file {}: {}",
                    ingestionResponse.errors.size,
                    traceId,
                    ingestionResponse.errors
                )
            } else {
                logger.info(
                    "\n\t[INFO] [document_ai_service] Sent generation {} linked to trace {}",
                    generationId,
                    traceId
                )
            }
        } catch (e: Exception) {
            logger.warn("\n\t[WARN] [document_ai_service] Failed to send generation to Langfuse: {}", e.message)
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

    /**
     * Check if the content type is supported for AI processing.
     * Also checks the file extension when the MIME type is generic (e.g., application/octet-stream).
     */
    fun isContentTypeSupported(contentType: String, filename: String? = null): Boolean {
        val normalizedType = contentType.lowercase().split(";").first().trim()

        // First check if it's a known text MIME type
        if (SUPPORTED_TYPES.any { normalizedType.startsWith(it) }) {
            return true
        }

        // For generic types like application/octet-stream, check the file extension
        if (normalizedType == "application/octet-stream" && filename != null) {
            val extension = filename.substringAfterLast('.', "").lowercase()
            if (extension.isNotEmpty() && TEXT_FILE_EXTENSIONS.contains(extension)) {
                logger.debug(
                    "\n\t[DEBUG] [document_ai_service] File '{}' has text extension '{}', treating as text",
                    filename,
                    extension
                )
                return true
            }
        }

        // Also check extension for any unrecognized MIME type
        if (filename != null) {
            val extension = filename.substringAfterLast('.', "").lowercase()
            if (extension.isNotEmpty() && TEXT_FILE_EXTENSIONS.contains(extension)) {
                logger.debug(
                    "\n\t[DEBUG] [document_ai_service] File '{}' has text extension '{}', treating as text despite MIME type '{}'",
                    filename, extension, normalizedType
                )
                return true
            }
        }

        return false
    }

    /**
     * Process a document and generate AI metadata.
     *
     * @param content The document content as a string
     * @param filename The filename (used for logging)
     * @return AiMetadataRequestDTO ready to be sent to FileService
     */
    fun processDocument(
        content: String,
        filename: String,
        fileId: UUID,
        userFeedback: String? = null,
        uploadedByUsername: String? = null,
        langfuseTraceId: String = fileId.toString(),
    ): AiMetadataRequestDTO {
        val span = tracer.nextSpan().name("DocumentAiService.processDocument").start()
        try {
            tracer.withSpan(span).use {
                span.tag("file.id", fileId.toString())
                span.tag("file.name", filename)
                span.tag("content.length", content.length.toString())
                logger.info("\n\t[INFO] [document_ai_service] Starting AI processing for file: {}", filename)

                // Truncate very large documents to avoid token limits
                val truncatedContent = if (content.length > 15000) {
                    logger.warn("\n\t[WARN] [document_ai_service] Document too large, truncating to 15000 chars")
                    span.event("content_truncated")
                    content.take(15000) + "\n\n[Document truncated for processing...]"
                } else {
                    content
                }

                return try {
                    val userPrompt = applyUserFeedback(resolveDocumentUserPrompt(truncatedContent), userFeedback)

                    logger.debug("\n\t[DEBUG] [document_ai_service] Sending prompt to LLM")
                    span.event("llm_request_sent")

                    val responseEntity = chatClient.prompt()
                        .system(SYSTEM_PROMPT)
                        .user(userPrompt)
                        .call()
                        .responseEntity(AiMetadata::class.java)

                    val aiMetadata = responseEntity.entity
                        ?: throw IllegalStateException("Empty AI metadata response")
                    val tokenUsage = extractTokenUsage(responseEntity.response?.metadata?.usage)
                    span.event("llm_response_received")
                    span.tag("ai.sensitivity", aiMetadata.sensitivity)
                    span.tag("ai.tags.count", aiMetadata.tags.size.toString())

                    logger.info(
                        "\n\t[INFO] [document_ai_service] AI processing completed successfully for: {}",
                        filename
                    )
                    logger.debug(
                        "\n\t[DEBUG] [document_ai_service] Generated summary length: {}, tags count: {}, sensitivity: {}",
                        aiMetadata.summary.length, aiMetadata.tags.size, aiMetadata.sensitivity
                    )

                    sendGenerationToLangfuse(
                        traceId = langfuseTraceId,
                        input = mapOf(
                            "fileId" to fileId.toString(),
                            "type" to "document",
                            "filename" to filename,
                            "uploadedByUsername" to uploadedByUsername,
                            "prompts" to mapOf(
                                "system" to SYSTEM_PROMPT,
                                "user" to userPrompt
                            )
                        ),
                        output = mapOf(
                            "summary" to aiMetadata.summary,
                            "tags" to aiMetadata.tags,
                            "sensitivity" to aiMetadata.sensitivity
                        ),
                        tokenUsage = tokenUsage
                    )

                    // Parse sensitivity level
                    val sensitivityLevel = try {
                        SensitivityLevel.valueOf(aiMetadata.sensitivity.uppercase().replace(" ", "_"))
                    } catch (_: IllegalArgumentException) {
                        logger.warn(
                            "\n\t[WARN] [document_ai_service] Unknown sensitivity '{}', defaulting to INTERNAL",
                            aiMetadata.sensitivity
                        )
                        SensitivityLevel.INTERNAL
                    }

                    span.event("metadata_extraction_completed")
                    AiMetadataRequestDTO(
                        status = AiProcessingStatus.COMPLETED,
                        summary = aiMetadata.summary,
                        tags = aiMetadata.tags,
                        sensitivity = sensitivityLevel
                    )

                } catch (e: Exception) {
                    span.error(e)
                    span.event("metadata_extraction_failed")
                    val userPrompt = applyUserFeedback(resolveDocumentUserPrompt(truncatedContent), userFeedback)
                    sendGenerationToLangfuse(
                        traceId = langfuseTraceId,
                        input = mapOf(
                            "fileId" to fileId.toString(),
                            "type" to "document",
                            "filename" to filename,
                            "uploadedByUsername" to uploadedByUsername,
                            "prompts" to mapOf(
                                "system" to SYSTEM_PROMPT,
                                "user" to userPrompt
                            )
                        ),
                        output = mapOf(
                            "status" to "FAILED",
                            "error" to (e.message ?: "Unknown error")
                        )
                    )
                    logger.error("\n\t[ERROR] [document_ai_service] AI processing failed for file: {}", filename, e)
                    AiMetadataRequestDTO(
                        status = AiProcessingStatus.FAILED,
                        errorMessage = "AI processing failed: ${e.message?.take(500)}"
                    )
                }
            }
        }finally {
            span.end()
        }
    }

    fun processImage(
        imageBytes: ByteArray,
        contentType: String,
        filename: String,
        fileId: UUID,
        userFeedback: String? = null,
        uploadedByUsername: String? = null,
        langfuseTraceId: String = fileId.toString(),
    ): AiMetadataRequestDTO {
        logger.info("\n\t[INFO] [document_ai_service] Starting AI Vision processing for image: {}", filename)

        val media = Media(MimeTypeUtils.parseMimeType(contentType), ByteArrayResource(imageBytes))

        return try {
            logger.debug("\n\t[DEBUG] [document_ai_service] Sending image to LLM (Vision Model)")

            val userPrompt = applyUserFeedback(USER_PROMPT_IMAGE, userFeedback)

            val responseEntity = chatClient.prompt()
                .options(
                    OpenAiChatOptions.builder()
                        .withModel("meta-llama/llama-4-scout-17b-16e-instruct")
                        .build()
                )
                .system(SYSTEM_PROMPT_IMAGE)
                .user { u ->
                    u.text(userPrompt)
                    u.media(media)
                }
                .call()
                .responseEntity<AiMetadata>()

            val aiMetadata = responseEntity.entity
                ?: throw IllegalStateException("Empty AI metadata response")
            val tokenUsage = extractTokenUsage(responseEntity.response?.metadata?.usage)

            logger.info("\n\t[INFO] [document_ai_service] AI Vision processing completed for: {}", filename)

            sendGenerationToLangfuse(
                traceId = langfuseTraceId,
                input = mapOf(
                    "fileId" to fileId.toString(),
                    "type" to "image",
                    "filename" to filename,
                    "contentType" to contentType,
                    "sizeBytes" to imageBytes.size,
                    "uploadedByUsername" to uploadedByUsername,
                    "prompts" to mapOf(
                        "system" to SYSTEM_PROMPT_IMAGE,
                        "user" to userPrompt
                    )
                ),
                output = mapOf(
                    "summary" to aiMetadata.summary,
                    "tags" to aiMetadata.tags,
                    "sensitivity" to aiMetadata.sensitivity
                ),
                tokenUsage = tokenUsage
            )

            val sensitivityLevel = try {
                SensitivityLevel.valueOf(aiMetadata.sensitivity.uppercase().replace(" ", "_"))
            } catch (_: Exception) {
                SensitivityLevel.INTERNAL
            }

            AiMetadataRequestDTO(
                status = AiProcessingStatus.COMPLETED,
                summary = aiMetadata.summary,
                tags = aiMetadata.tags,
                sensitivity = sensitivityLevel
            )
        } catch (e: Exception) {
            sendGenerationToLangfuse(
                traceId = langfuseTraceId,
                input = mapOf(
                    "fileId" to fileId.toString(),
                    "type" to "image",
                    "filename" to filename,
                    "contentType" to contentType,
                    "sizeBytes" to imageBytes.size,
                    "uploadedByUsername" to uploadedByUsername,
                    "prompts" to mapOf(
                        "system" to SYSTEM_PROMPT_IMAGE,
                        "user" to applyUserFeedback(USER_PROMPT_IMAGE, userFeedback)
                    )
                ),
                output = mapOf(
                    "status" to "FAILED",
                    "error" to (e.message ?: "Unknown error")
                )
            )
            logger.error("\n\t[ERROR] [document_ai_service] Vision processing failed for file: {}", filename, e)
            AiMetadataRequestDTO(
                status = AiProcessingStatus.FAILED,
                errorMessage = "Vision processing failed: ${e.message?.take(500)}"
            )
        }
    }

    /**
     * Create an unsupported content type response.
     */
    fun createUnsupportedResponse(contentType: String): AiMetadataRequestDTO {
        logger.info(
            "\n\t[INFO] [document_ai_service] Content type '{}' is not supported for AI processing",
            contentType
        )
        return AiMetadataRequestDTO(
            status = AiProcessingStatus.UNSUPPORTED,
            errorMessage = "Content type '$contentType' is not supported for AI processing. Supported: Text, PDF, Images, Video."
        )
    }

    fun processVideoFrames(
        frames: List<ByteArray>,
        filename: String,
        fileId: UUID,
        userFeedback: String? = null,
        uploadedByUsername: String? = null,
        langfuseTraceId: String = fileId.toString(),
    ): AiMetadataRequestDTO {
        logger.info("\n\t[INFO] [document_ai_service] Analyzing {} frames extracted from: {}", frames.size, filename)

        return try {
            val userPrompt = applyUserFeedback(resolveVideoUserPrompt(filename), userFeedback)

            val responseEntity = chatClient.prompt()
                .options(
                    OpenAiChatOptions.builder()
                        .withModel("meta-llama/llama-4-scout-17b-16e-instruct")
                        .build()
                )
                .system(SYSTEM_PROMPT_VIDEO)
                .user { u ->
                    u.text(userPrompt)

                    frames.forEach { frameBytes ->
                        u.media(Media(MimeTypeUtils.IMAGE_JPEG, ByteArrayResource(frameBytes)))
                    }
                }
                .call()
                .responseEntity<AiMetadata>()

            val aiMetadata = responseEntity.entity
                ?: throw IllegalStateException("Empty AI metadata response")
            val tokenUsage = extractTokenUsage(responseEntity.response?.metadata?.usage)

            sendGenerationToLangfuse(
                traceId = langfuseTraceId,
                input = mapOf(
                    "fileId" to fileId.toString(),
                    "type" to "video",
                    "filename" to filename,
                    "framesCount" to frames.size,
                    "uploadedByUsername" to uploadedByUsername,
                    "prompts" to mapOf(
                        "system" to SYSTEM_PROMPT_VIDEO,
                        "user" to userPrompt
                    )
                ),
                output = mapOf(
                    "summary" to aiMetadata.summary,
                    "tags" to aiMetadata.tags,
                    "sensitivity" to aiMetadata.sensitivity
                ),
                tokenUsage = tokenUsage
            )

            val sensitivityLevel = try {
                SensitivityLevel.valueOf(aiMetadata.sensitivity.uppercase().replace(" ", "_"))
            } catch (_: Exception) {
                logger.warn(
                    "\n\t[WARN] [document_ai_service] Unknown sensitivity '{}', defaulting to INTERNAL",
                    aiMetadata.sensitivity
                )
                SensitivityLevel.INTERNAL
            }

            AiMetadataRequestDTO(
                status = AiProcessingStatus.COMPLETED,
                summary = aiMetadata.summary,
                tags = aiMetadata.tags,
                sensitivity = sensitivityLevel
            )
        } catch (e: Exception) {
            val userPrompt = applyUserFeedback(resolveVideoUserPrompt(filename), userFeedback)
            sendGenerationToLangfuse(
                traceId = langfuseTraceId,
                input = mapOf(
                    "fileId" to fileId.toString(),
                    "type" to "video",
                    "filename" to filename,
                    "framesCount" to frames.size,
                    "uploadedByUsername" to uploadedByUsername,
                    "prompts" to mapOf(
                        "system" to SYSTEM_PROMPT_VIDEO,
                        "user" to userPrompt
                    )
                ),
                output = mapOf(
                    "status" to "FAILED",
                    "error" to (e.message ?: "Unknown error")
                )
            )
            logger.error("\n\t[ERROR] [document_ai_service] Multi-frame analysis failed for: {}", filename, e)
            AiMetadataRequestDTO(
                status = AiProcessingStatus.FAILED,
                errorMessage = "Multi-frame analysis failed: ${e.message?.take(300)}"
            )
        }
    }
}
