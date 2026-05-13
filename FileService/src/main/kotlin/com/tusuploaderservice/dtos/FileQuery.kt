package com.tusuploaderservice.dtos

import com.tusuploaderservice.models.UploadStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "Sortable fields for file queries")
enum class SortField {
    SIZE, FILENAME, CONTENT_TYPE, STATUS, CREATED_AT, COMPLETED_AT
}

@Schema(description = "Sort direction")
enum class SortDirection { ASC, DESC }

@Schema(description = "Sort specification for queries")
data class SortSpec(@field:Schema(description = "Field to sort by") val field: SortField, @field:Schema(description = "Direction") val direction: SortDirection)

@Schema(description = "Filter and pagination options for listing files")
data class FileQuery(
    @field:Schema(description = "Exact size match")
    val size: Long? = null,

    @field:Schema(description = "Filename substring to match")
    val filename: String? = null,

    @field:Schema(description = "Content type to match")
    val contentType: String? = null,

    @field:Schema(description = "Upload status to filter")
    val status: UploadStatus? = null,

    @field:Schema(description = "Minimum size (inclusive)")
    val minSize: Long? = null,

    @field:Schema(description = "Maximum size (inclusive)")
    val maxSize: Long? = null,

    @field:Schema(description = "Only files created after this timestamp")
    val createdAfter: Instant? = null,

    @field:Schema(description = "Only files created before this timestamp")
    val createdBefore: Instant? = null,

    @field:Schema(description = "Only files completed after this timestamp")
    val completedAfter: Instant? = null,

    @field:Schema(description = "Only files completed before this timestamp")
    val completedBefore: Instant? = null,

    @field:Schema(description = "Exact creation timestamp filter")
    val createdAt: Instant? = null,

    @field:Schema(description = "Exact completion timestamp filter")
    val completedAt: Instant? = null,

    @field:Schema(description = "Optional sort specification")
    val sort: SortSpec? = null,

    @field:Schema(description = "Page number (zero-based)")
    val page: Int? = null,

    @field:Schema(description = "Page size")
    val pageSize: Int? = null
,
    @field:Schema(description = "Exact owner id to filter")
    val ownerId: String? = null,

    @field:Schema(description = "Department to filter")
    val department: String? = null,

    @field:Schema(description = "Organization to filter")
    val organization: String? = null
)