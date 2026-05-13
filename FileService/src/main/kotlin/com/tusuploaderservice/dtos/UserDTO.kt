package com.tusuploaderservice.dtos

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

enum class Role {
    ADMIN,
    STAFF,
    MANAGER
}

@Schema(description = "User representation returned by the service")
data class UserDTO(
    @field:Schema(description = "User unique identifier", example = "7a81627d-9d6d-4dfc-bcd7-32255e64be50")
    val id: UUID?,

    @field:Schema(description = "User email address", example = "user@example.com")
    val email: String,

    @field:Schema(description = "Username used for login", example = "mario.rossi")
    val username: String? = null,

    @field:Schema(description = "Role assigned to the user", example = "STAFF")
    val role: Role,

    @field:Schema(description = "Full name of the user", example = "Mario Rossi")
    val fullName: String,

    @field:Schema(description = "Department of the user", example = "Engineering")
    val department: String?,

    @field:Schema(description = "Organization of the user", example = "PoliTO")
    val organization: String?,

    @field:Schema(description = "Flag indicating soft deletion of the user")
    val deleted: Boolean
)
