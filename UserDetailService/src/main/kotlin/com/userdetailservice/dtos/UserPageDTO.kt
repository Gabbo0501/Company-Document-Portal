package com.userdetailservice.dtos

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Sort metadata used in pageable responses")
data class SortInfo(
    @field:Schema(description = "Whether sort is empty", example = "true")
    val empty: Boolean,

    @field:Schema(description = "Whether sorted", example = "false")
    val sorted: Boolean,

    @field:Schema(description = "Whether unsorted", example = "true")
    val unsorted: Boolean
)

@Schema(description = "Pageable metadata")
data class PageableInfo(
    @field:Schema(description = "Page number (0-based)", example = "0")
    val pageNumber: Int,

    @field:Schema(description = "Page size", example = "10")
    val pageSize: Int,

    @field:Schema(description = "Sort metadata")
    val sort: SortInfo,

    @field:Schema(description = "Offset (number of elements to skip)", example = "0")
    val offset: Long,

    @field:Schema(description = "Whether the result is paged", example = "true")
    val paged: Boolean,

    @field:Schema(description = "Whether the result is unpaged", example = "false")
    val unpaged: Boolean
)

@Schema(description = "Paged response for users (content + pagination metadata)")
data class UserPageDTO(
    @field:Schema(description = "Page content: list of users")
    val content: List<UserDTO>,

    @field:Schema(description = "Pageable metadata")
    val pageable: PageableInfo,

    @field:Schema(description = "Total number of elements", example = "1")
    val totalElements: Long,

    @field:Schema(description = "Total number of pages", example = "1")
    val totalPages: Int,

    @field:Schema(description = "Whether this is the last page", example = "true")
    val last: Boolean,

    @field:Schema(description = "Page size", example = "10")
    val size: Int,

    @field:Schema(description = "Current page number (0-based)", example = "0")
    val number: Int,

    @field:Schema(description = "Sort metadata")
    val sort: SortInfo,

    @field:Schema(description = "Whether this is the first page", example = "true")
    val first: Boolean,

    @field:Schema(description = "Number of elements on this page", example = "1")
    val numberOfElements: Int,

    @field:Schema(description = "Whether the page is empty", example = "false")
    val empty: Boolean
)

