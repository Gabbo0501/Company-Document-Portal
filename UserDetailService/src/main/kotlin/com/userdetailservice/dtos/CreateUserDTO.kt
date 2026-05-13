package com.userdetailservice.dtos

import com.userdetailservice.models.Role
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank

@Schema(description = "DTO for creating a new user")
data class CreateUserDTO(
    @field:NotBlank
    @field:Schema(description = "Full name of the user", example = "Mario Rossi", required = true)
    val fullName: String,

    @field:NotBlank
    @field:Email
    @field:Schema(description = "User email address", example = "mario.rossi@example.com", required = true)
    val email: String,

    @field:NotBlank
    @field:Schema(description = "Username used for Keycloak login", example = "mario.rossi", required = true)
    val username: String = "",

    @field:NotBlank
    @field:Schema(description = "Password for the user account", example = "SecurePass123!", required = true)
    val password: String,

    @field:NotBlank
    @field:Schema(description = "Organization the user belongs to", example = "PoliTO", required = true)
    val organization: String = "",

    @field:Schema(description = "Role assigned to the user", example = "STAFF", required = true)
    val role: Role,

    @field:Schema(description = "Department of the user", example = "CS")
    val department: String? = null,

    @field:Schema(description = "Storage quota in bytes", example = "1073741824")
    val storageQuota: Long? = null,

    @field:Schema(description = "Free-form notes about the user", example = "Temporary test account")
    val notes: String? = null
)
