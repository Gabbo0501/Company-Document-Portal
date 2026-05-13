package com.userdetailservice.dtos

import com.userdetailservice.models.Role
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Email

@Schema(description = "DTO for updating an existing user")
data class UpdateUserDTO(
    @field:Schema(description = "Full name of the user", example = "Mario Rossi")
    val fullName: String? = null,

    @field:Email
    @field:Schema(description = "User email address", example = "mario.rossi@example.com")
    val email: String? = null,

    @field:Schema(description = "Username used for Keycloak login", example = "mario.rossi")
    val username: String? = null,

    @field:Schema(description = "New password for the user account (leave empty to keep current)", example = "NewSecurePass123!")
    val password: String? = null,

    @field:Schema(description = "Organization the user belongs to", example = "PoliTO")
    val organization: String? = null,

    @field:Schema(description = "Role assigned to the user", example = "STAFF")
    val role: Role? = null,

    @field:Schema(description = "Department of the user", example = "CS")
    val department: String? = null,

    @field:Schema(description = "Storage quota in bytes", example = "1073741824")
    val storageQuota: Long? = null,

    @field:Schema(description = "Free-form notes about the user", example = "Temporary test account")
    val notes: String? = null
)
