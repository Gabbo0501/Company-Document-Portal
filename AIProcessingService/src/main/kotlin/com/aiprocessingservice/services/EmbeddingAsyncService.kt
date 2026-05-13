package com.aiprocessingservice.services

import org.slf4j.LoggerFactory
import org.springframework.ai.document.Document
import org.springframework.ai.transformer.splitter.TokenTextSplitter
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class EmbeddingAsyncService(
    private val vectorStore: VectorStore
) {
    private val logger = LoggerFactory.getLogger(EmbeddingAsyncService::class.java)
    private val splitter = TokenTextSplitter()

    @Async("embeddingExecutor")
    fun processAsync(
        fileVersionId: UUID,
        text: String,
        ownerId: UUID,
        sensitivity: String,
        fileName: String
    ) {
        logger.info("\n\t[INFO] [embedding_service][process] Starting async embedding for fileVersionId={}", fileVersionId)

        try {
            val metadata = mutableMapOf<String, Any>(
                "fileVersionId" to fileVersionId.toString(),
                "ownerUserId" to ownerId.toString(),
                "sensitivity" to sensitivity,
                "fileName" to fileName
            )

            val baseDocument = Document(text, metadata)
            val splitDocuments = splitter.split(baseDocument)

            val documentsWithIndex = splitDocuments.mapIndexed { index, doc ->
                Document(
                    doc.content,
                    doc.metadata + mapOf("chunkIndex" to index.toString())
                )
            }

            vectorStore.add(documentsWithIndex)

            logger.info("\n\t[INFO] [embedding_service][process] Completed async embedding for fileVersionId={}", fileVersionId)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [embedding_service][process] Failed for fileVersionId={}: {}", fileVersionId, e.message)
        }
    }
}