package com.tusuploaderservice.dtos

import com.fasterxml.jackson.annotation.JsonIgnore
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileVersion
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "Logical file entity with references to versions")
data class FileDTO(
    @field:Schema(description = "File unique identifier", example = "7a81627d-9d6d-4dfc-bcd7-32255e64be50")
    val id: UUID?,

    @field:Schema(description = "Owner identifier of the file")
    val ownerId: String,

    @field:Schema(description = "Department of the file owner")
    val department: String?,

    @field:Schema(description = "Organization of the file owner")
    val organization: String?,

    @field:Schema(description = "Current (latest) file version")
    @JsonIgnore
    val currentVersion: FileVersion?,

    @field:Schema(description = "Cached latest filename for quick queries")
    val latestFileName: String?,

    @field:Schema(description = "Cached latest checksum")
    val latestChecksum: String?,

    @field:Schema(description = "Cached latest content type")
    val latestContentType: String?,

    @field:Schema(description = "Cached latest size in bytes")
    val latestSize: Long?,

    @field:Schema(description = "Serialized sharing rules (JSON)")
    val sharingRulesJson: String?,

    @field:Schema(description = "List of historical file versions")
    @JsonIgnore
    val versions: MutableList<FileVersion>,

    @field:Schema(description = "File creation timestamp")
    val createdAt: Instant,

    @field:Schema(description = "File last updated timestamp")
    val updatedAt: Instant
    )

fun File.toDTO(): FileDTO = FileDTO(
    id,
    ownerId,
    department,
    organization,
    currentVersion,
    latestFilename,
    latestChecksum,
    latestContentType,
    latestSize,
    sharingRulesJson,
    versions,
    createdAt,
    updatedAt
)
