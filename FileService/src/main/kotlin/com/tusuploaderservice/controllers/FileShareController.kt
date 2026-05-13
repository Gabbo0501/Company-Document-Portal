package com.tusuploaderservice.controllers

import com.tusuploaderservice.dtos.FileShareDTO
import com.tusuploaderservice.dtos.toDTO
import com.tusuploaderservice.exceptions.ErrorResponse
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.services.FileShareService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "File Sharing", description = "Rest API for sharing files with users")
@RestController
@RequestMapping("/api/files")
class FileShareController(
    private val fileShareService: FileShareService
) {

    /*  Get all shares for a specific file  */
    @Operation(summary = "Get all shares for a specific file", description = "Retrieve all shares associated with a given file ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved shares",
            content = [Content(array = ArraySchema(schema = Schema(implementation = FileShareDTO::class)))]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File not found\"}")]
            )]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF')")
    @GetMapping("/{id}/shares")
    fun getFileShares(@PathVariable id: UUID): ResponseEntity<List<FileShareDTO>> {
        val shares = fileShareService.getSharesForFile(id)
        return ResponseEntity.ok(shares)
    }

    /*  POST /api/v1/files/{id}/shares?userId=<uuid>&permission=READ
        Create a new share for a file  */
    @Operation(summary = "Create a new share for a file", description = "Create a new share for a specific file by providing the user ID and permission level.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "201", description = "Share created successfully",
            content = [Content(schema = Schema(implementation = FileShareDTO::class))]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File or user not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File or user not found\"}")]
            )]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - Invalid user ID format",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Invalid user ID example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"Invalid user ID format\"}")]
            )]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - Invalid user role",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Invalid user role example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"Invalid user role\"}")]
            )]
        ),
        ApiResponse(responseCode = "409", description = "Conflict - Share already exists for the specified file and user",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "ConflictExample", summary = "Share already exists example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":409,\"error\":\"Conflict\",\"message\":\"Share already exists for file and user\"}")]
            )]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF')")
    @PostMapping("/{id}/shares")
    fun createFileShare(
        @PathVariable id: UUID,
        @RequestParam userId: String,
        @RequestParam(defaultValue = "READ") permission: Permission
    ): ResponseEntity<FileShareDTO> {
        val share = fileShareService.createShare(id, userId, permission)
        return ResponseEntity.status(HttpStatus.CREATED).body(share)
    }

    /*  Get all files shared with a specific user   */
    @Operation(summary = "Get all files shared with a specific user", description = "Retrieve all files that have been shared with a given user ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully retrieved shared files",
            content = [Content(array = ArraySchema(schema = Schema(implementation = FileShareDTO::class)))]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - Invalid user ID format",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Invalid user ID example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"Invalid user ID format\"}")]
            )]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - User with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "User not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"User not found\"}")]
            )]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN','MANAGER') or #userId == principal.claims['sub']")
    @GetMapping("/shared-with/{userId}")
    fun getFilesSharedWithUser(@PathVariable userId: String): ResponseEntity<List<FileShareDTO>> {
        val shares = fileShareService.getFilesSharedWithUser(userId)
        return ResponseEntity.ok(shares)
    }

    /*  Delete a specific share  */
    @Operation(summary = "Delete a specific share", description = "Delete a specific share for a file using the file ID and share ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "204", description = "Share deleted successfully"),
        ApiResponse(responseCode = "404", description = "Not Found - File or share with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File or share not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File or share not found\"}")]
            )]
        )
    ])
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF')")
    @DeleteMapping("/{id}/shares/{shareId}")
    fun deleteFileShare(
        @PathVariable id: UUID,
        @PathVariable shareId: UUID
    ): ResponseEntity<Void> {
        fileShareService.deleteShare(id, shareId)
        return ResponseEntity.noContent().build()
    }
}
