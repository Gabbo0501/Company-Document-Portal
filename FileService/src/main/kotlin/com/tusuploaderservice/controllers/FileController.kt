package com.tusuploaderservice.controllers
import com.tusuploaderservice.config.TusProperties
import com.tusuploaderservice.dtos.AiMetadataRequestDTO
import com.tusuploaderservice.dtos.AiMetadataResponseDTO
import com.tusuploaderservice.dtos.AiAnalysisReprocessRequestDTO
import com.tusuploaderservice.dtos.AiAnalysisValidateRequestDTO
import com.tusuploaderservice.dtos.FileDTO
import com.tusuploaderservice.dtos.FileQuery
import com.tusuploaderservice.dtos.FileQueryRequest
import com.tusuploaderservice.dtos.FileQueryResponse
import com.tusuploaderservice.dtos.MetadataUpdate
import com.tusuploaderservice.dtos.PaginatedResponse
import com.tusuploaderservice.dtos.SortDirection
import com.tusuploaderservice.dtos.SortField
import com.tusuploaderservice.dtos.SortSpec
import com.tusuploaderservice.models.UploadStatus
import com.tusuploaderservice.services.FileService
import com.tusuploaderservice.services.UploadService
import com.tusuploaderservice.exceptions.ErrorResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.io.InputStreamResource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.format.DateTimeParseException

@Tag(name = "Files", description = "Rest API for files management")
@RestController
@RequestMapping("/api/files")
class FileController(private val fileService: FileService,private val uploadService: UploadService, private val tusProperties: TusProperties) {

    @Operation(summary = "Get filtered and paginated list of files", description = "Retrieve a paginated list of files with optional filtering parameters.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully retrieved list of files",
            content = [Content(schema = Schema(implementation = PaginatedResponse::class))]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF')")
    @GetMapping("")
    fun filterFiles(
        @RequestParam(required = false) size: Long?,
        @RequestParam(required = false) minSize: Long?,
        @RequestParam(required = false) maxSize: Long?,
        @RequestParam(required = false) filename: String?,
        @RequestParam(required = false) contentType: String?,
        @RequestParam(required = false) ownerId: String?,
        @RequestParam(required = false) department: String?,
        @RequestParam(required = false) organization: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) createdAt: String?,
        @RequestParam(required = false) createdAfter: String?,
        @RequestParam(required = false) createdBefore: String?,
        @RequestParam(required = false) completedAt: String?,
        @RequestParam(required = false) completedAfter: String?,
        @RequestParam(required = false) completedBefore: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false, defaultValue = "10") pageSize: Int
    ): ResponseEntity<PaginatedResponse<FileDTO>> {
        val params = parseFileQueryParams(size, minSize, maxSize, filename, contentType, ownerId, department, organization, status,
            createdAt, createdAfter, createdBefore, completedAt, completedAfter, completedBefore, sort, page, pageSize)
        return ResponseEntity.ok(fileService.getFilteredFiles(params))
    }

    // Helper function to parse query parameters
    private fun parseFileQueryParams(
        size: Long?,
        minSize: Long?,
        maxSize: Long?,
        filename: String?,
        contentType: String?,
        ownerId: String?,
        department: String?,
        organization: String?,
        status: String?,
        createdAt: String?,
        createdAfter: String?,
        createdBefore: String?,
        completedAt: String?,
        completedAfter: String?,
        completedBefore: String?,
        sort: String?,
        page: Int,
        pageSize: Int
    ): FileQuery {
        val safePage = page.coerceAtLeast(0)
        val safePageSize = pageSize.coerceIn(1, 200)

        val parsedStatus = status?.let { s -> UploadStatus.values().firstOrNull { it.name.equals(s, true) } }
        val parsedCreatedAt = try { createdAt?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }
        val parsedCreatedAfter = try { createdAfter?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }
        val parsedCreatedBefore = try { createdBefore?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }
        val parsedCompletedAt = try { completedAt?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }
        val parsedCompletedAfter = try { completedAfter?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }
        val parsedCompletedBefore = try { completedBefore?.let { Instant.parse(it) } } catch (_: DateTimeParseException) { null }

        // Format expected: "field-direction" e.g. "created_at-desc" or "filename-asc"
        // Find the last hyphen to split field from direction
        val sortSpec = sort?.takeIf { it.isNotBlank() }?.let { s ->
            val lastHyphenIndex = s.lastIndexOf('-')
            if (lastHyphenIndex > 0) {
                val fieldName = s.substring(0, lastHyphenIndex).replace("-", "_").uppercase()
                val dirPart = s.substring(lastHyphenIndex + 1)
                val field = SortField.values().firstOrNull { it.name == fieldName }
                val dir = if (dirPart.equals("desc", true)) SortDirection.DESC else SortDirection.ASC
                field?.let { SortSpec(it, dir) }
            } else {
                val fieldName = s.replace("-", "_").uppercase()
                val field = SortField.values().firstOrNull { it.name == fieldName }
                field?.let { SortSpec(it, SortDirection.ASC) }
            }
        }

        return FileQuery(
            size = size,
            filename = filename?.takeIf { it.isNotBlank() },
            contentType = contentType?.takeIf { it.isNotBlank() },
            status = parsedStatus,
            minSize = minSize,
            maxSize = maxSize,
            createdAfter = parsedCreatedAfter,
            createdBefore = parsedCreatedBefore,
            completedAfter = parsedCompletedAfter,
            completedBefore = parsedCompletedBefore,
            createdAt = parsedCreatedAt,
            completedAt = parsedCompletedAt,
            sort = sortSpec,
            page = safePage,
            pageSize = safePageSize,
            ownerId = ownerId?.takeIf { it.isNotBlank() },
            department = department?.takeIf { it.isNotBlank() },
            organization = organization?.takeIf { it.isNotBlank() }
        )
    }

    @Operation(summary = "Get my files", description = "Retrieve files owned by the current user.")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/my")
    fun getMyFiles(
        @RequestParam(required = false) size: Long?,
        @RequestParam(required = false) minSize: Long?,
        @RequestParam(required = false) maxSize: Long?,
        @RequestParam(required = false) filename: String?,
        @RequestParam(required = false) contentType: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) createdAt: String?,
        @RequestParam(required = false) createdAfter: String?,
        @RequestParam(required = false) createdBefore: String?,
        @RequestParam(required = false) completedAt: String?,
        @RequestParam(required = false) completedAfter: String?,
        @RequestParam(required = false) completedBefore: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false, defaultValue = "10") pageSize: Int
    ): ResponseEntity<PaginatedResponse<FileDTO>> {
        val params = parseFileQueryParams(size, minSize, maxSize, filename, contentType, null, null, null, status, 
            createdAt, createdAfter, createdBefore, completedAt, completedAfter, completedBefore, sort, page, pageSize)
        return ResponseEntity.ok(fileService.getMyFiles(params))
    }

    @Operation(summary = "Get all files (admin only)", description = "Retrieve all files in the system.")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/all")
    fun getAllFiles(
        @RequestParam(required = false) size: Long?,
        @RequestParam(required = false) minSize: Long?,
        @RequestParam(required = false) maxSize: Long?,
        @RequestParam(required = false) filename: String?,
        @RequestParam(required = false) contentType: String?,
        @RequestParam(required = false) ownerId: String?,
        @RequestParam(required = false) department: String?,
        @RequestParam(required = false) organization: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) createdAt: String?,
        @RequestParam(required = false) createdAfter: String?,
        @RequestParam(required = false) createdBefore: String?,
        @RequestParam(required = false) completedAt: String?,
        @RequestParam(required = false) completedAfter: String?,
        @RequestParam(required = false) completedBefore: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false, defaultValue = "10") pageSize: Int
    ): ResponseEntity<PaginatedResponse<FileDTO>> {
        val params = parseFileQueryParams(size, minSize, maxSize, filename, contentType, ownerId, department, organization, status, 
            createdAt, createdAfter, createdBefore, completedAt, completedAfter, completedBefore, sort, page, pageSize)
        return ResponseEntity.ok(fileService.getAllFiles(params))
    }

    @Operation(summary = "Get department files", description = "Retrieve files from the current user's department.")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/department")
    fun getDepartmentFiles(
        @RequestParam(required = false) size: Long?,
        @RequestParam(required = false) minSize: Long?,
        @RequestParam(required = false) maxSize: Long?,
        @RequestParam(required = false) filename: String?,
        @RequestParam(required = false) contentType: String?,
        @RequestParam(required = false) ownerId: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) createdAt: String?,
        @RequestParam(required = false) createdAfter: String?,
        @RequestParam(required = false) createdBefore: String?,
        @RequestParam(required = false) completedAt: String?,
        @RequestParam(required = false) completedAfter: String?,
        @RequestParam(required = false) completedBefore: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false, defaultValue = "10") pageSize: Int
    ): ResponseEntity<PaginatedResponse<FileDTO>> {
        val params = parseFileQueryParams(size, minSize, maxSize, filename, contentType, ownerId, null, null, status, 
            createdAt, createdAfter, createdBefore, completedAt, completedAfter, completedBefore, sort, page, pageSize)
        return ResponseEntity.ok(fileService.getDepartmentFiles(params))
    }

    @Operation(summary = "Get shared files", description = "Retrieve files shared with the current user.")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/shared")
    fun getSharedFiles(
        @RequestParam(required = false) size: Long?,
        @RequestParam(required = false) minSize: Long?,
        @RequestParam(required = false) maxSize: Long?,
        @RequestParam(required = false) filename: String?,
        @RequestParam(required = false) contentType: String?,
        @RequestParam(required = false) ownerId: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) createdAt: String?,
        @RequestParam(required = false) createdAfter: String?,
        @RequestParam(required = false) createdBefore: String?,
        @RequestParam(required = false) completedAt: String?,
        @RequestParam(required = false) completedAfter: String?,
        @RequestParam(required = false) completedBefore: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false, defaultValue = "10") pageSize: Int
    ): ResponseEntity<PaginatedResponse<FileDTO>> {
        val params = parseFileQueryParams(size, minSize, maxSize, filename, contentType, ownerId, null, null, status, 
            createdAt, createdAfter, createdBefore, completedAt, completedAfter, completedBefore, sort, page, pageSize)
        return ResponseEntity.ok(fileService.getSharedFiles(params))
    }

    @Operation(summary = "Get file by ID", description = "Retrieve a file by its unique ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully retrieved file",
            content = [Content(schema = Schema(implementation = FileDTO::class))]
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
    @RequestMapping("/{id}", method = [RequestMethod.GET])
    fun getFile(@PathVariable id: String): ResponseEntity<FileDTO> {
        return ResponseEntity.ok(fileService.getFileById(id))
    }

    @Operation(summary = "Patch file metadata", description = "Update the metadata of an existing file by its unique ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully updated file metadata",
            content = [Content(schema = Schema(implementation = FileDTO::class))]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - Input validation failed",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Bad request example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"filename must not be blank\"}")]
            )]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File not found\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/{id}")
    fun patchFile(
        @PathVariable id: String,
        @RequestBody body: MetadataUpdate
    ): ResponseEntity<FileDTO> {
        if (body.filename != null && body.filename.isBlank()) {
            return ResponseEntity.badRequest().build()
        }
        return ResponseEntity.ok(fileService.patchMetadata(id, body))
    }

    @Operation(summary = "Soft delete file by ID", description = "Soft delete a file by its unique ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "204", description = "No Content - Successfully soft deleted file",
            content = [Content(schema = Schema(hidden = true))]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File not found\"}")]
            )]
        )
    ])

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{id}")
    fun deleteFile(@PathVariable id: String): ResponseEntity<Void> {
        fileService.softDelete(id)
        return ResponseEntity.noContent().build()
    }

    @Operation(summary = "Download file by ID", description = "Download a file by its unique ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully prepared file for download",
            content = [Content(mediaType = "application/octet-stream")]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File not found\"}")]
            )]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF', 'AI-WORKER')")
    @GetMapping("/{id}/download")
    fun downloadFile(@PathVariable id: String): ResponseEntity<InputStreamResource> {
        val payload = fileService.prepareDownload(id)
        val cd = ContentDisposition.builder("attachment").filename(payload.filename, StandardCharsets.UTF_8).build()

        var builder = ResponseEntity.ok().contentType(payload.contentType)
        if (payload.contentLength != null) builder = builder.contentLength(payload.contentLength)
        builder = builder.header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())

        return builder.body(payload.resource)
    }

    @Operation(summary = "Create a new TUS upload session", description = "Initiate a new TUS upload session for a file by its unique ID.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "201", description = "Created - Successfully initiated file upload",
            content = [Content(schema = Schema(implementation = Map::class))]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - Input validation failed",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "BadRequestExample", summary = "Bad request example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":400,\"error\":\"Bad Request\",\"message\":\"Upload-Length header missing or invalid\"}")]
            )]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "NotFoundExample", summary = "File not found example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":404,\"error\":\"Not Found\",\"message\":\"File not found\"}")]
            )]
        ),
        ApiResponse(responseCode = "412", description = "Precondition Failed - TUS extension not supported",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class),
                examples = [ExampleObject(name = "PreconditionFailedExample", summary = "Precondition failed example", value = "{\"timestamp\":\"2025-11-25T12:00:00Z\",\"status\":412,\"error\":\"Precondition Failed\",\"message\":\"Tus version not supported\"}")]
            )]
        )
    ])

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF')")
    @PostMapping("/{fileId}/versions")
    fun updateFile(@PathVariable fileId: String, req: HttpServletRequest, res: HttpServletResponse): ResponseEntity<Map<String, String>>{
        val tusVersion = req.getHeader("Tus-Resumable")

        val uploadLength = req.getHeader("Upload-Length")?.toLongOrNull()

        val metadataHeader = req.getHeader("Upload-Metadata") ?: ""

        // Allocate a new upload ID and persist initial state
        val upload = uploadService.createUploadWithValidation(uploadLength, metadataHeader, tusVersion, fileId)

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

    @Operation(summary = "Update AI metadata for a file", description = "Store AI-generated metadata (summary, tags, sensitivity) for a file. Only accessible by AI worker service.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully updated AI metadata",
            content = [Content(schema = Schema(implementation = AiMetadataResponseDTO::class))]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        )
    ])
    @PreAuthorize("hasRole('AI-WORKER')")
    @PostMapping("/{fileId}/ai-metadata")
    fun updateAiMetadata(
        @PathVariable fileId: String,
        @RequestBody request: AiMetadataRequestDTO
    ): ResponseEntity<AiMetadataResponseDTO> {
        val response = fileService.updateAiMetadata(fileId, request)
        return ResponseEntity.ok(response)
    }

    @Operation(summary = "Get AI metadata for a file", description = "Retrieve AI-generated metadata for a file.")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully retrieved AI metadata",
            content = [Content(schema = Schema(implementation = AiMetadataResponseDTO::class))]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        )
    ])
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{fileId}/ai-metadata")
    fun getAiMetadata(@PathVariable fileId: String): ResponseEntity<AiMetadataResponseDTO> {
        val response = fileService.getAiMetadata(fileId)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "Retry AI processing for a file", 
        description = "Re-trigger AI processing for a file that has FAILED status. Only file owner or admin can retry. The file status will be reset to PENDING and re-queued for AI processing."
    )
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Ok - Successfully re-queued AI processing",
            content = [Content(schema = Schema(implementation = AiMetadataResponseDTO::class))]
        ),
        ApiResponse(responseCode = "400", description = "Bad Request - File is not in FAILED status",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        ),
        ApiResponse(responseCode = "403", description = "Forbidden - User is not authorized to retry",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        ),
        ApiResponse(responseCode = "404", description = "Not Found - File with specified ID does not exist",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        )
    ])
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{fileId}/ai-retry")
    fun retryAiProcessing(@PathVariable fileId: String): ResponseEntity<AiMetadataResponseDTO> {
        val response = fileService.retryAiProcessing(fileId)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "Validate AI metadata for a file",
        description = "Allow owner/admin to confirm or reject AI metadata and optionally provide textual feedback."
    )
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{fileId}/ai-analysis/validate")
    fun validateAiAnalysis(
        @PathVariable fileId: String,
        @RequestBody request: AiAnalysisValidateRequestDTO,
    ): ResponseEntity<AiMetadataResponseDTO> {
        val response = fileService.validateAiAnalysis(fileId, request)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "Reprocess AI metadata for a file",
        description = "Allow owner/admin to manually trigger a new AI analysis and optionally provide feedback for the new run."
    )
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{fileId}/ai-analysis/reprocess")
    fun reprocessAiAnalysis(
        @PathVariable fileId: String,
        @RequestBody(required = false) request: AiAnalysisReprocessRequestDTO?,
    ): ResponseEntity<AiMetadataResponseDTO> {
        val response = fileService.reprocessAiAnalysis(fileId, request ?: AiAnalysisReprocessRequestDTO())
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "Query documents using RAG",
        description = "Ask questions about your accessible documents. The system will search through documents you have access to and provide AI-generated answers based strictly on document content."
    )
    @ApiResponses(value = [
        ApiResponse(
            responseCode = "200",
            description = "Successfully generated answer",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = FileQueryResponse::class)
            )]
        ),
        ApiResponse(
            responseCode = "400",
            description = "Bad Request - Invalid query parameters",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        ),
        ApiResponse(
            responseCode = "401",
            description = "Unauthorized",
            content = [Content(
                mediaType = "application/json",
                schema = Schema(implementation = ErrorResponse::class)
            )]
        )
    ])
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/query")
    fun queryDocuments(@RequestBody request: FileQueryRequest): ResponseEntity<FileQueryResponse> {
        val response = fileService.queryDocuments(request)
        return ResponseEntity.ok(response)
    }
}
