package com.tusuploaderservice.dtos

data class FileQueryRequest(
    val question: String,
    val topK: Int = 5,
    val scope: String? = null,
    val fileId: String? = null
)

data class FileQueryResponse(
    val answer: String,
    val sources: List<FileQuerySource>,
    val totalChunksFound: Int
)

data class FileQuerySource(
    val fileVersionId: String,
    val fileName: String?,
    val chunkIndex: Int,
    val preview: String
)

data class AiRagQueryRequest(
    val question: String,
    val userId: String,
    val userName: String? = null,
    val userDepartment: String? = null,
    val topK: Int = 5,
    val filterByFileVersionIds: List<String>? = null
)

data class AiRagQueryResponse(
    val answer: String,
    val sources: List<AiDocumentSource>,
    val totalChunksFound: Int
)

data class AiDocumentSource(
    val fileVersionId: String,
    val chunkIndex: Int,
    val content: String,
    val similarity: Double
)