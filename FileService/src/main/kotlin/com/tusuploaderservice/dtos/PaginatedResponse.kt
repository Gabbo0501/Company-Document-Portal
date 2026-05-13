package com.tusuploaderservice.dtos

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Generic paginated response wrapper")
data class PaginatedResponse<T>(
    @field:Schema(description = "List of items for the current page")
    val items: List<T>,

    @field:Schema(description = "Current page number (zero-based)", example = "0")
    val page: Int,

    @field:Schema(description = "Size of the page", example = "10")
    val pageSize: Int,

    @field:Schema(description = "Total number of elements matching the query", example = "123")
    val totalElements: Long,

    @field:Schema(description = "Total number of pages", example = "13")
    val totalPages: Int
)
