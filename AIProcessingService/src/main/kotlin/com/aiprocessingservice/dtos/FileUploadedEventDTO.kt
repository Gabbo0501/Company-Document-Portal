package com.aiprocessingservice.dtos

import java.io.Serializable
import java.util.UUID

enum class AiEventTrigger {
    UPLOAD,
    REPROCESS,
    VALIDATE,
}

data class FileUploadedEventDTO(
    val fileVersionId: UUID,
    val fileId: UUID,
    val ownerUserId: UUID,
    val ownerUsername: String? = null,
    val ownerDepartment: String? = null,
    val filename: String,
    val contentType: String,
    val trigger: AiEventTrigger = AiEventTrigger.UPLOAD,
    val validationAccepted: Boolean? = null,
    val feedback: String? = null,
    val actorUserId: UUID? = null,
    val actorUsername: String? = null,
    val traceId: String? = null,
) : Serializable