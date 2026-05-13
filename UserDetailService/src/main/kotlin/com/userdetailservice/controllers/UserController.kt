package com.userdetailservice.controllers

import com.userdetailservice.dtos.*
import com.userdetailservice.exceptions.ErrorResponse
import com.userdetailservice.services.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.data.domain.Page
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.bind.annotation.*
import java.util.*

@Tag(name = "Users", description = "Rest API for user management")
@CrossOrigin(origins = ["http://localhost:5173"], allowCredentials = "true")
@RestController
@RequestMapping("/api/users")
class UserController(private val userService: UserService) {

    @Operation(
        summary = "Get paginated list of users",
        description = "Retrieve a paginated list of users with optional page and size parameters."
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200", description = "Ok - Successfully retrieved list of users",
                content = [Content(schema = Schema(implementation = UserPageDTO::class))]
            )
        ]
    )
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    fun listUsers(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "10") size: Int,
        @RequestParam(required = false) fullName: String?,
        @RequestParam(required = false) username: String?,
        @RequestParam(required = false) email: String?,
        @RequestParam(required = false) role: String?,
        @RequestParam(required = false) department: String?,
        @RequestParam(required = false) organization: String?,
        @RequestParam(required = false, defaultValue = "fullName-asc") sort: String?
    ): Page<UserDTO> =
        userService.getAllUsers(
            page = page,
            size = size,
            fullName = fullName,
            username = username,
            email = email,
            role = role,
            department = department,
            organization = organization,
            sort = sort
        ).map { it.toDTO() }


    @Operation(
        summary = "Get current authenticated user details",
        description = "Retrieve details for the currently logged-in user."
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200", description = "Ok - Successfully retrieved user",
                content = [Content(schema = Schema(implementation = UserDTO::class))]
            ),
            ApiResponse(responseCode = "401", description = "Unauthorized - No valid token provided")
        ]
    )
    @GetMapping("/me")
    fun getMe(principal: JwtAuthenticationToken): ResponseEntity<UserDTO> {
        val userIdString = principal.name

        val userId = UUID.fromString(userIdString)
        return ResponseEntity.ok(userService.getUserByIdOrThrow(userId).toDTO())
    }

    @Operation(summary = "Get user by ID", description = "Retrieve a user by their unique ID.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200", description = "Ok - Successfully retrieved user",
                content = [Content(schema = Schema(implementation = UserDTO::class))]
            ),
            ApiResponse(
                responseCode = "404", description = "Not Found - User with specified ID does not exist",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "NotFoundExample",
                        summary = "User not found example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"User not found\"}"
                    )]
                )]
            )
        ]
    )
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    fun getUser(@PathVariable id: UUID): ResponseEntity<UserDTO> =
        ResponseEntity.ok(userService.getUserByIdOrThrow(id).toDTO())

    @Operation(summary = "Create a new user", description = "Create a new user with the provided details.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "201", description = "Created - Successfully created a new user",
                content = [Content(schema = Schema(implementation = UserDTO::class))]
            ),
            ApiResponse(
                responseCode = "400", description = "Bad Request - Input validation failed",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "BadRequestExample",
                        summary = "Bad request example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"fullName must not be blank\"}"
                    )]
                )]
            ),
            ApiResponse(
                responseCode = "409", description = "Conflict - User with the same details already exists",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "ConflictExample",
                        summary = "Conflict example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":409,\"error\":\"Conflict\",\"message\":\"User already exists\"}"
                    )]
                )]
            )
        ]
    )
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    fun createUser(@Valid @RequestBody createUserDTO: CreateUserDTO): ResponseEntity<UserDTO> {
        val createdUser = userService.createUser(createUserDTO).toDTO()
        return ResponseEntity.status(HttpStatus.CREATED).body(createdUser)
    }

    @Operation(
        summary = "Update an existing user",
        description = "Update the details of an existing user by their unique ID."
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200", description = "Ok - Successfully updated user",
                content = [Content(schema = Schema(implementation = UserDTO::class))]
            ),
            ApiResponse(
                responseCode = "400", description = "Bad Request - Input validation failed",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "BadRequestUpdateExample",
                        summary = "Bad request (update) example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"email is invalid\"}"
                    )]
                )]
            ),
            ApiResponse(
                responseCode = "404", description = "Not Found - User with specified ID does not exist",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "NotFoundUpdateExample",
                        summary = "Not found (update) example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"User not found\"}"
                    )]
                )]
            )
        ]
    )
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}")
    fun updateUser(
        @PathVariable id: UUID,
        @Valid @RequestBody updateUserDTO: UpdateUserDTO
    ): ResponseEntity<UserDTO> =
        ResponseEntity.ok(userService.updateUser(id, updateUserDTO).toDTO())

    @Operation(summary = "Delete a user", description = "Delete a user by their unique ID. This operation completely removes the user from Keycloak and performs a soft delete in the local database.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "204", description = "No Content - Successfully deleted user from Keycloak and soft deleted from local database",
                content = [Content(schema = Schema(hidden = true))]
            ),
            ApiResponse(
                responseCode = "404", description = "Not Found - User with specified ID does not exist",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "NotFoundDeleteExample",
                        summary = "Not found (delete) example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"User not found\"}"
                    )]
                )]
            ),
            ApiResponse(
                responseCode = "400", description = "Bad Request - Failed to delete user from Keycloak",
                content = [Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class),
                    examples = [ExampleObject(
                        name = "BadRequestDeleteExample",
                        summary = "Bad request (delete) example",
                        value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"Failed to delete user from Keycloak\"}"
                    )]
                )]
            )
        ]
    )
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    fun deleteUser(@PathVariable id: UUID): ResponseEntity<Void> {
        userService.softDeleteUserOrThrow(id)
        return ResponseEntity.noContent().build()
    }
}
