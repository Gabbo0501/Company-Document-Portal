package com.tusuploaderservice.dtos

import io.swagger.v3.oas.annotations.media.Schema
import java.io.Serializable
import java.util.UUID

enum class AiEventTrigger {
    UPLOAD,
    REPROCESS,
    VALIDATE
}

@Schema(description = "Event payload published when AI-related processing is requested")
data class FileUploadedEventDTO(
    @field:Schema(description = "Unique identifier of the specific file version", example = "7a81627d-9d6d-4dfc-bcd7-32255e64be50")
    val fileVersionId: UUID,

    @field:Schema(description = "Unique identifier of the file container", example = "123e4567-e89b-12d3-a456-426614174000")
    val fileId: UUID,

    @field:Schema(description = "UUID of the user who owns the file", example = "987fcdeb-51a2-43d7-9876-543210987654")
    val ownerUserId: UUID,

    @field:Schema(description = "Display name of the owner user")
    val ownerUsername: String? = null,

    @field:Schema(description = "Department of the owner user")
    val ownerDepartment: String? = null,

    @field:Schema(description = "Original filename", example = "document.txt")
    val filename: String,

    @field:Schema(description = "MIME type of the file", example = "text/plain")
    val contentType: String,

    @field:Schema(description = "Event trigger type", example = "UPLOAD")
    val trigger: AiEventTrigger = AiEventTrigger.UPLOAD,

    @field:Schema(description = "User validation decision for AI metadata, used on VALIDATE events")
    val validationAccepted: Boolean? = null,

    @field:Schema(description = "Optional user feedback for AI metadata validation/reprocess")
    val feedback: String? = null,

    @field:Schema(description = "User id who triggered validate/reprocess")
    val actorUserId: UUID? = null,

    @field:Schema(description = "Display name of user who triggered validate/reprocess")
    val actorUsername: String? = null,

    @field:Schema(description = "Canonical distributed trace identifier for end-to-end correlation")
    val traceId: String? = null,
) : Serializable