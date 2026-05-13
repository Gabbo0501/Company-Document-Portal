package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.AiRagQueryRequest
import com.tusuploaderservice.dtos.AiRagQueryResponse
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException

class AIProcessingServiceClientUnitTest {

    private lateinit var keycloakTokenService: KeycloakTokenService
    private lateinit var restClientBuilder: RestClient.Builder
    private lateinit var restClient: RestClient
    private lateinit var requestBodyUriSpec: RestClient.RequestBodyUriSpec
    private lateinit var requestBodySpec: RestClient.RequestBodySpec
    private lateinit var responseSpec: RestClient.ResponseSpec

    private lateinit var aiClient: AIProcessingServiceClient
    private val serviceUrl = "http://localhost:8081"

    @BeforeEach
    fun setUp() {
        keycloakTokenService = mockk()
        restClientBuilder = mockk()
        restClient = mockk()
        requestBodyUriSpec = mockk()
        requestBodySpec = mockk()
        responseSpec = mockk()

        every { restClientBuilder.baseUrl(serviceUrl) } returns restClientBuilder
        every { restClientBuilder.build() } returns restClient

        aiClient = AIProcessingServiceClient(serviceUrl, restClientBuilder, keycloakTokenService)
    }

    @Test
    fun `queryDocuments successfully returns response`() {
        val request = AiRagQueryRequest("What is the meaning of life?", "user-123", "User", "Dept")
        val mockResponse = AiRagQueryResponse("42", emptyList(), 1)
        val token = "valid-token"

        every { keycloakTokenService.getAccessToken() } returns token
        
        every { restClient.post() } returns requestBodyUriSpec
        every { requestBodyUriSpec.uri("/api/rag/query") } returns requestBodySpec
        every { requestBodySpec.header(any(), any()) } returns requestBodySpec
        every { requestBodySpec.body(any<Any>()) } returns requestBodySpec
        every { requestBodySpec.retrieve() } returns responseSpec
        every { responseSpec.body(AiRagQueryResponse::class.java) } returns mockResponse

        val response = aiClient.queryDocuments(request)

        assertNotNull(response)
        assertEquals("42", response?.answer)
        assertEquals(1, response?.totalChunksFound)
        
        verify(exactly = 1) { keycloakTokenService.getAccessToken() }
        verify(exactly = 1) { restClient.post() }
        verify(exactly = 1) { responseSpec.body(AiRagQueryResponse::class.java) }
    }

    @Test
    fun `queryDocuments returns null when RestClientException is thrown`() {
        val request = AiRagQueryRequest("What are the docs?", "user-123")
        val token = "valid-token"

        every { keycloakTokenService.getAccessToken() } returns token
        
        every { restClient.post() } returns requestBodyUriSpec
        every { requestBodyUriSpec.uri("/api/rag/query") } returns requestBodySpec
        every { requestBodySpec.header(any(), any()) } returns requestBodySpec
        every { requestBodySpec.body(any<Any>()) } returns requestBodySpec
        every { requestBodySpec.retrieve() } throws RestClientException("Connection refused")

        val response = aiClient.queryDocuments(request)

        assertNull(response)
        
        verify(exactly = 1) { keycloakTokenService.getAccessToken() }
    }

    @Test
    fun `queryDocuments returns null when token fetching fails`() {
        val request = AiRagQueryRequest("Test?", "user-123")

        every { keycloakTokenService.getAccessToken() } throws RestClientException("No token")
        
        val response = aiClient.queryDocuments(request)

        assertNull(response)
        
        verify(exactly = 1) { keycloakTokenService.getAccessToken() }
        verify(exactly = 0) { restClient.post() }
    }
}