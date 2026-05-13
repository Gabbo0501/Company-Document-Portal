package com.aiprocessingservice.controllers

import com.aiprocessingservice.dtos.RagQueryRequest
import com.aiprocessingservice.dtos.RagQueryResponse
import com.aiprocessingservice.services.RagQueryService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@Tag(name = "RAG Queries", description = "API for querying documents using Retrieval-Augmented Generation")
@RestController
@RequestMapping("/api/rag")
class RagController(
    private val ragQueryService: RagQueryService
) {
    @Operation(summary = "Query documents", description = "Queries accessible documents using RAG (Retrieval-Augmented Generation).")
    @ApiResponses(value = [
        ApiResponse(responseCode = "200", description = "Successfully generated answer"),
        ApiResponse(responseCode = "401", description = "Unauthorized")
    ])
    @PostMapping("/query")
    @PreAuthorize("isAuthenticated()")
    fun queryDocuments(@RequestBody request: RagQueryRequest): ResponseEntity<RagQueryResponse> {
        try {
            val response = ragQueryService.queryDocuments(request)
            return ResponseEntity.ok(response)
        } catch (e: Exception) {
            throw e
        }
    }
}
