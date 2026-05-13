package com.tusuploaderservice.controllers

import com.tusuploaderservice.config.TusProperties
import com.tusuploaderservice.exceptions.ErrorResponse
import com.tusuploaderservice.exceptions.TusVersionNotSupportedException
import com.tusuploaderservice.exceptions.TusExtensionNotSupportedException
import com.tusuploaderservice.exceptions.InvalidUploadOffset
import com.tusuploaderservice.services.UploadService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.security.access.prepost.PreAuthorize

@Tag(name = "Uploads", description = "Endpoints for managing file uploads using the TUS protocol")
@RestController
@RequestMapping("/api/files/uploads")
class UploadController(private val uploadService: UploadService, private val tusProperties: TusProperties) {

    @Operation(summary = "Handle OPTIONS request for TUS protocol compliance", description = "Responds with supported TUS versions, extensions, and maximum upload size.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "204", description = "No Content - Successfully returned TUS protocol information")
    ])

    @RequestMapping("", method = [RequestMethod.OPTIONS])
    fun optionsHandler(res: HttpServletResponse): ResponseEntity<Void> {
        res.addHeader("tus-version", tusProperties.supportedVersions.joinToString(","))
        res.addHeader("tus-extension", tusProperties.extensions)
        res.addHeader("tus-max-size", tusProperties.maxSize.toString())

        return ResponseEntity.noContent().build()
    }

    @Operation(summary = "Create a new upload", description = "Initiates a new file upload session and returns the upload ID and initial offset.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "201", description = "Created - Successfully created a new upload session"),
        ApiResponse(responseCode = "400", description = "Bad Request - Invalid request headers",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Bad request example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"invalid request headers\"}")]
            )]
        ),
        ApiResponse(responseCode = "413", description = "Payload Too Large - Upload exceeds maximum allowed size",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PayloadTooLargeExample", summary = "Payload too large example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":413,\"error\":\"Payload Too Large\",\"message\":\"upload exceeds maximum allowed size\"}")]
            )]
        ),
        ApiResponse(responseCode = "412", description = "Precondition Failed - Unsupported TUS version",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PreconditionFailedExample", summary = "Precondition failed example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":412,\"error\":\"Precondition Failed\",\"message\":\"tus version not supported\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/", "")
    fun createUpload(req: HttpServletRequest, res: HttpServletResponse): ResponseEntity<Map<String, String>> {

        val tusVersion = req.getHeader("Tus-Resumable")

        val uploadLength = req.getHeader("Upload-Length")?.toLongOrNull()

        val metadataHeader = req.getHeader("Upload-Metadata") ?: ""

        // Allocate a new upload ID and persist initial state
        val upload = uploadService.createUploadWithValidation(uploadLength, metadataHeader, tusVersion, null)

        // Set response headers
        val location = "http://localhost:8080/api/files/uploads/${upload.id}"
        res.addHeader("location", location)
        res.addHeader("tus-resumable", tusProperties.supportedVersion)
        res.addHeader("tus-extension", tusProperties.extensions)
        res.addHeader("tus-version", tusProperties.supportedVersions.joinToString(","))
        upload.metadata?.let { meta ->
            if (meta.isNotBlank()) {
                res.addHeader("Upload-Metadata", meta)
            }
        }

        // Respond with 201 Created and Location header
        val body = mapOf(
            "id" to upload.id.toString(),
            "offset" to upload.totalOffset.toString()
        )
        return ResponseEntity.status(HttpStatus.CREATED).body(body)
    }

    @Operation(summary = "Get upload status", description = "Retrieves the current status of an upload, including offset and length.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "OK - Successfully retrieved upload status"),
        ApiResponse(responseCode = "404", description = "Not Found - Upload not found",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "Upload not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"upload not found\"}")]
            )]
        ),
        ApiResponse(responseCode = "412", description = "Precondition Failed - Unsupported TUS version",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PreconditionFailedExample", summary = "Precondition failed example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":412,\"error\":\"Precondition Failed\",\"message\":\"tus version not supported\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Persistence error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"cannot retrieve upload with the specified id\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @RequestMapping("/{id}", method = [RequestMethod.HEAD])
    fun headUpload(@PathVariable id: String, res: HttpServletResponse): ResponseEntity<Void> {
        val upload = uploadService.findUploadById(id)

        res.addHeader("tus-resumable", tusProperties.supportedVersion)
        res.addHeader("upload-offset", upload.totalOffset.toString())
        res.addHeader("upload-length", upload.size.toString())

        return ResponseEntity.status(HttpStatus.OK).build()
    }

    @Operation(summary = "Upload a file chunk", description = "Appends a chunk of data to an existing upload session.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "204", description = "No Content - Successfully appended chunk to upload"),
        ApiResponse(responseCode = "400", description = "Bad Request - Invalid request headers",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Bad request example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"invalid request headers\"}")]
            )]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - Upload not found",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "Upload not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"upload not found\"}")]
            )]
        ),
        ApiResponse(responseCode = "409", description = "Conflict - Invalid upload offset",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "ConflictExample", summary = "Conflict example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":409,\"error\":\"Conflict\",\"message\":\"invalid upload offset\"}")]
            )]
        ),
        ApiResponse(responseCode = "412", description = "Precondition Failed - Unsupported TUS version",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PreconditionFailedExample", summary = "Precondition failed example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":412,\"error\":\"Precondition Failed\",\"message\":\"tus version not supported\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Checksum mismatch error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"upload checksum mismatch\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Storage error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"storage error\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Persistence error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"failed to append chunk to upload\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @RequestMapping("/{id}", method = [RequestMethod.PATCH])
    fun patchUpload(@PathVariable id: String, req: HttpServletRequest, res: HttpServletResponse): ResponseEntity<Void> {
        val upload = uploadService.findUploadById(id)

        // validate tus-resumable header against the list of supported versions
        val tusVersion = req.getHeader("Tus-Resumable")
        val tusVersionsList = tusVersion?.split(",")?.map { it.trim() } ?: emptyList()
        if (tusVersionsList.isEmpty() || tusVersionsList.none { tusProperties.supportedVersions.contains(it) }) {
            throw TusVersionNotSupportedException()
        }

        val offset = req.getHeader("upload-offset")?.toLongOrNull()
            ?: throw InvalidUploadOffset("Missing upload offset")

        // Check Content-Type (accept with or without charset parameter)
        val contentType = req.contentType?.split(";")?.firstOrNull()?.trim()
        if (contentType != "application/offset+octet-stream") {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build()
        }

        val bytes = req.inputStream.readBytes()
        val checksumHeader = req.getHeader("Upload-Checksum")

        val newOffset = uploadService.appendChunk(upload.id.toString(), offset, bytes, checksumHeader)

        res.addHeader("upload-offset", newOffset.toString())
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build()
    }

    
    @Operation(summary = "Delete an upload", description = "Terminates and deletes an existing upload session.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "204", description = "No Content - Successfully deleted the upload"),
        ApiResponse(responseCode = "404", description = "Not Found - Upload not found",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "Upload not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"upload not found\"}")]
            )]
        ),
        ApiResponse(responseCode = "412", description = "Precondition Failed - Unsupported TUS version or termination extension not supported",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PreconditionFailedExample", summary = "Precondition failed example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":412,\"error\":\"Precondition Failed\",\"message\":\"tus version not supported\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Persistence error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"failed to delete upload\"}")]
            )]
        ),
        ApiResponse(responseCode = "500", description = "Internal Server Error - Storage error",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "InternalServerErrorExample", summary = "Internal server error example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"storage error\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{id}")
    fun deleteUpload(
        @PathVariable id: String,
        req: HttpServletRequest,
        res: HttpServletResponse
    ): ResponseEntity<Void> {
        val tusVersion = req.getHeader("Tus-Resumable")
        val tusExtensions = req.getHeader("Tus-Extension")
        // validate tus-resumable header against supported versions list (be lenient like PATCH)
        val tusVersionsListDel = tusVersion?.split(",")?.map { it.trim() } ?: emptyList()
        if (tusVersionsListDel.isEmpty() || tusVersionsListDel.none { tusProperties.supportedVersions.contains(it) }) {
            throw TusVersionNotSupportedException()
        }
        if (tusExtensions == null || !tusExtensions.contains("termination")) throw TusExtensionNotSupportedException("Termination extension is not supported")

        uploadService.deleteUpload(id.toString())

        res.addHeader("tus-resumable", tusProperties.supportedVersion)
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build()
    }
}
