package com.aiprocessingservice.dtos

data class RagQueryRequest(
    val question: String,
    val userId: String,
    val userName: String? = null,
    val userDepartment: String? = null,
    val topK: Int = 5,
    val filterByFileVersionIds: List<String>? = null
)

data class RagQueryResponse(
    val answer: String,
    val sources: List<DocumentSource>,
    val totalChunksFound: Int
)

data class DocumentSource(
    val fileVersionId: String,
    val chunkIndex: Int,
    val content: String,
    val similarity: Double
)
