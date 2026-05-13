package com.tusuploaderservice.dtos

import com.fasterxml.jackson.annotation.JsonFormat
import com.tusuploaderservice.models.MergeMode
import com.tusuploaderservice.models.Upload
import com.tusuploaderservice.models.UploadStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "TUS upload transient record")
data class UploadDTO(
    @field:Schema(description = "Upload identifier", example = "7a81627d-9d6d-4dfc-bcd7-32255e64be50")
    val id: UUID?,

    @field:Schema(description = "Owner identifier of the upload")
    val ownerId: String?,

    @field:Schema(description = "Department of the uploader")
    val department: String?,

    @field:Schema(description = "Organization of the uploader")
    val organization: String?,

    @field:Schema(description = "Declared total size for the upload", example = "12345")
    val size: Long,

    @field:Schema(description = "Current uploaded offset", example = "1024")
    val totalOffset: Long,

    @field:Schema(description = "Filename declared in upload metadata", example = "file.txt")
    val metaFileName: String,

    @field:Schema(description = "Content type declared in upload metadata", example = "text/plain")
    val metaContentType: String,

    @field:Schema(description = "Checksum declared in upload metadata (optional)", example = "sha1:abcd1234")
    val metaChecksum: String?,

    @field:Schema(description = "Current upload status")
    val status: UploadStatus,

    @field:Schema(description = "Raw upload-metadata header string (if present)")
    val metadata: String?,

    @field:JsonFormat(shape = JsonFormat.Shape.STRING)
    @field:Schema(description = "Creation timestamp of the upload record")
    val createdAt: Instant,

    @field:Schema(description = "Temporary object key in storage used while the upload is in progress")
    val tempObjectKey: String,

    @field:Schema(description = "Merge mode used when combining partial uploads (if any)")
    val mergeMode: MergeMode?
)

fun Upload.toDTO(): UploadDTO = UploadDTO(
    id,
    ownerId,
    department,
    organization,
    size,
    totalOffset,
    metaFileName!!,
    metaContentType!!,
    metaChecksum,
    status,
    metadata,
    createdAt,
    tempObjectKey!!,
    mergeMode,
)
