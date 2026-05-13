package com.aiprocessingservice.dtos

/**
 * Data class representing AI-generated metadata for a document.
 * Used for deserializing LLM responses via Spring AI's entity() method.
 */
data class AiMetadata(
    val summary: String,
    val tags: List<String>,
    val sensitivity: String
)

/**
 * Enum representing the processing status of AI metadata generation.
 */
enum class AiProcessingStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    UNSUPPORTED
}

/**
 * Enum representing sensitivity levels for documents.
 */
enum class SensitivityLevel {
    PUBLIC,
    INTERNAL,
    CONFIDENTIAL,
    HIGHLY_CONFIDENTIAL
}

/**
 * Request DTO to send AI metadata to FileService.
 */
data class AiMetadataRequestDTO(
    val status: AiProcessingStatus,
    val summary: String? = null,
    val tags: List<String>? = null,
    val sensitivity: SensitivityLevel? = null,
    val errorMessage: String? = null
)

data class AiMetadataResponseDTO(
    val summary: String,
    val tags: List<String>,
    val sensitivity: String
)