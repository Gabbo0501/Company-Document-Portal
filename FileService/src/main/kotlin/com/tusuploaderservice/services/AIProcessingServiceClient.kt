package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.AiRagQueryRequest
import com.tusuploaderservice.dtos.AiRagQueryResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.slf4j.Logger
import org.slf4j.LoggerFactory

@Service
class AIProcessingServiceClient(
    @param:Value("\${aiprocessing.service.url}")
    private val aiProcessingServiceUrl: String,
    restClientBuilder: RestClient.Builder,
    private val keycloakTokenService: KeycloakTokenService
) {
    private val logger: Logger = LoggerFactory.getLogger(AIProcessingServiceClient::class.java)

    private val restClient: RestClient = restClientBuilder
        .baseUrl(aiProcessingServiceUrl)
        .build()

    fun queryDocuments(request: AiRagQueryRequest): AiRagQueryResponse? {
        logger.debug("\n\t[DEBUG] [ai_client][rag_query] Calling RAG query endpoint\n\tquestion={}\n\tserviceUrl={}", 
            request.question.take(50), aiProcessingServiceUrl)

        return try {
            val token = keycloakTokenService.getAccessToken()
            val response = restClient.post()
                .uri("/api/rag/query")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .body(request)
                .retrieve()
                .body(AiRagQueryResponse::class.java)

            logger.info("\n\t[INFO] [ai_client][rag_query] RAG query completed successfully\n\ttotalChunks={}", response?.totalChunksFound)
            response
        } catch (ex: RestClientException) {
            logger.error("\n\t[ERROR] [ai_client][rag_query] Failed to query RAG endpoint\n\tserviceUrl={}\n\tmessage={}", 
                aiProcessingServiceUrl, ex.message, ex)
            null
        }
    }
}
