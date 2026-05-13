package com.userdetailservice.dtos

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.userdetailservice.models.Role
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "DTO representing user details")
@JsonIgnoreProperties(ignoreUnknown = true)
data class UserDTO(
    @field:Schema(description = "Unique identifier of the user", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6", readOnly = true)
    val id: UUID?,

    @field:Schema(description = "Full name of the user", example = "Mario Rossi")
    val fullName: String,

    @field:Schema(description = "User email address", example = "mario.rossi@example.com")
    val email: String,

    @field:Schema(description = "Username used for Keycloak login", example = "mario.rossi")
    val username: String,

    @field:Schema(description = "Organization the user belongs to", example = "PoliTO")
    val organization: String?,

    @field:Schema(description = "Role assigned to the user", example = "STAFF")
    val role: Role,

    @field:Schema(description = "Department of the user", example = "CS")
    val department: String?,

    @field:Schema(description = "Storage quota in bytes", example = "1073741824")
    val storageQuota: Long?,

    @field:Schema(description = "Free-form notes about the user", example = "Temporary test account")
    val notes: String?,

    @field:Schema(description = "Timestamp of creation", type = "string", format = "date-time", example = "2025-11-25T12:34:56Z", readOnly = true)
    val createdAt: Instant?,

    @field:Schema(description = "Timestamp of last update", type = "string", format = "date-time", example = "2025-11-25T13:00:00Z", readOnly = true)
    val updatedAt: Instant?
)
