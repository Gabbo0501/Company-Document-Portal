package com.tusuploaderservice.dtos

import com.tusuploaderservice.models.AiProcessingStatus
import com.tusuploaderservice.models.SensitivityLevel
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "AI-generated metadata for a file version")
data class AiMetadataRequestDTO(
    @field:Schema(description = "AI processing status", example = "COMPLETED")
    val status: AiProcessingStatus,

    @field:Schema(description = "AI-generated summary of the document", example = "This document describes...")
    val summary: String? = null,

    @field:Schema(description = "AI-generated tags/keywords", example = "[\"finance\", \"report\", \"quarterly\"]")
    val tags: List<String>? = null,

    @field:Schema(description = "AI-determined sensitivity level", example = "INTERNAL")
    val sensitivity: SensitivityLevel? = null,

    @field:Schema(description = "Error message if processing failed", example = "Model timeout")
    val errorMessage: String? = null
)

@Schema(description = "User validation request for AI metadata")
data class AiAnalysisValidateRequestDTO(
    @field:Schema(description = "True if user confirms AI metadata is correct")
    val accepted: Boolean,

    @field:Schema(description = "Optional user feedback to explain validation decision")
    val feedback: String? = null,
)

@Schema(description = "Manual reprocess request for AI metadata")
data class AiAnalysisReprocessRequestDTO(
    @field:Schema(description = "Optional user note to guide next AI run")
    val feedback: String? = null,
)

@Schema(description = "AI metadata response for a file version")
data class AiMetadataResponseDTO(
    @field:Schema(description = "AI processing status")
    val status: AiProcessingStatus,

    @field:Schema(description = "AI-generated summary")
    val summary: String?,

    @field:Schema(description = "AI-generated tags")
    val tags: List<String>?,

    @field:Schema(description = "AI-determined sensitivity level")
    val sensitivity: SensitivityLevel?,

    @field:Schema(description = "Timestamp when AI processing completed")
    val processedAt: Instant?,

    @field:Schema(description = "Error message if processing failed")
    val errorMessage: String?,

    @field:Schema(description = "Whether a user validated the generated AI metadata")
    val validationAccepted: Boolean? = null,

    @field:Schema(description = "Optional user feedback left during validation")
    val validationFeedback: String? = null,

    @field:Schema(description = "Timestamp of manual validation")
    val validatedAt: Instant? = null,

    @field:Schema(description = "User id who validated the metadata")
    val validatedBy: String? = null,
)
