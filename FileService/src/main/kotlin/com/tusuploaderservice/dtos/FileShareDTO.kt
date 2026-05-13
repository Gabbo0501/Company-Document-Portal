package com.tusuploaderservice.dtos

import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.Permission
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "Representation of a file sharing relationship")
data class FileShareDTO(
    @field:Schema(description = "Share identifier", example = "7a81627d-9d6d-4dfc-bcd7-32255e64be50")
    val id: UUID?,

    @field:Schema(description = "Shared file representation")
    val file: FileDTO?,

    @field:Schema(description = "User the file is shared with")
    val sharedWith: UserDTO?,

    @field:Schema(description = "Granted permission for the share")
    val permission: Permission,

    @field:Schema(description = "Share creation timestamp")
    val createdAt: Instant,

    @field:Schema(description = "Share last update timestamp")
    val updatedAt: Instant
)

@Schema(description = "DTO used to create a file share")
data class CreateFileShareDTO(
    @field:Schema(description = "User identifier or email to share with", example = "friend@example.com")
    val userId: String,

    @field:Schema(description = "Permission to grant on the file")
    val permission: Permission
)

fun FileShare.toDTO(user: UserDTO? = null, file: FileDTO? = null): FileShareDTO = FileShareDTO(
    id = id,
    file = file,
    sharedWith = user,
    permission = permission,
    createdAt = createdAt,
    updatedAt = updatedAt
)
