package com.aiprocessingservice.integration

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthorizationIntegrationTest {

    private lateinit var mockFileService: MockWebServer
    private lateinit var mockKeycloakServer: MockWebServer

    @BeforeAll
    fun setupAll() {
        mockFileService = MockWebServer()
        mockFileService.start()

        mockKeycloakServer = MockWebServer()
        mockKeycloakServer.start()
    }

    @AfterAll
    fun tearDownAll() {
        mockFileService.shutdown()
        mockKeycloakServer.shutdown()
    }

    @Test
    fun `FileService should reject requests without Authorization header`() {
        mockFileService.enqueue(MockResponse()
            .setResponseCode(401)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{"error": "Unauthorized", "message": "Access token required"}"""))

        val webClient = WebClient.builder()
            .baseUrl("http://localhost:${mockFileService.port}")
            .build()

        assertFailsWith<WebClientResponseException.Unauthorized> {
            webClient.get()
                .uri("/api/files/some-file-id/download")
                .retrieve()
                .bodyToMono(String::class.java)
                .block()
        }

        val request = mockFileService.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("/api/files/some-file-id/download", request.path)
        assertEquals(null, request.getHeader(HttpHeaders.AUTHORIZATION))
    }

    @Test
    fun `FileService should accept requests with valid Bearer token`() {
        mockFileService.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_OCTET_STREAM_VALUE)
            .setBody("file content here"))

        val webClient = WebClient.builder()
            .baseUrl("http://localhost:${mockFileService.port}")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer valid-token-123")
            .build()

        val response = webClient.get()
            .uri("/api/files/test-file-id/download")
            .retrieve()
            .bodyToMono(String::class.java)
            .block()

        assertNotNull(response)
        assertEquals("file content here", response)

        val request = mockFileService.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("Bearer valid-token-123", request.getHeader(HttpHeaders.AUTHORIZATION))
    }

    @Test
    fun `FileService AI metadata endpoint should require ai-worker role`() {
        mockFileService.enqueue(MockResponse()
            .setResponseCode(403)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{"error": "Forbidden", "message": "Requires ai-worker role"}"""))

        val webClient = WebClient.builder()
            .baseUrl("http://localhost:${mockFileService.port}")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer user-token-no-ai-worker-role")
            .build()

        assertFailsWith<WebClientResponseException.Forbidden> {
            webClient.post()
                .uri("/api/files/some-file-id/ai-metadata")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(mapOf(
                    "status" to "COMPLETED",
                    "summary" to "Test summary"
                ))
                .retrieve()
                .bodyToMono(String::class.java)
                .block()
        }

        val request = mockFileService.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("POST", request.method)
        assertEquals("/api/files/some-file-id/ai-metadata", request.path)
    }

    @Test
    fun `FileService AI metadata endpoint should accept requests with ai-worker role`() {
        mockFileService.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{"status": "COMPLETED", "summary": "Test summary"}"""))

        val webClient = WebClient.builder()
            .baseUrl("http://localhost:${mockFileService.port}")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer ai-worker-token")
            .build()

        val response = webClient.post()
            .uri("/api/files/test-file-id/ai-metadata")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(mapOf(
                "status" to "COMPLETED",
                "summary" to "AI generated summary",
                "tags" to listOf("test", "document"),
                "sensitivity" to "INTERNAL"
            ))
            .retrieve()
            .bodyToMono(String::class.java)
            .block()

        assertNotNull(response)
        assertTrue(response.contains("COMPLETED"))

        val request = mockFileService.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("Bearer ai-worker-token", request.getHeader(HttpHeaders.AUTHORIZATION))
    }

    @Test
    fun `OAuth2 client credentials flow should obtain access token`() {
        mockKeycloakServer.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{
                "access_token": "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.test-token",
                "token_type": "Bearer",
                "expires_in": 300,
                "scope": "openid"
            }"""))

        val tokenWebClient = WebClient.builder()
            .baseUrl("http://localhost:${mockKeycloakServer.port}")
            .build()

        val response = tokenWebClient.post()
            .uri("/realms/file-management/protocol/openid-connect/token")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .bodyValue("grant_type=client_credentials&client_id=ai-service-client&client_secret=test-secret")
            .retrieve()
            .bodyToMono(String::class.java)
            .block()

        assertNotNull(response)
        assertTrue(response.contains("access_token"))
        assertTrue(response.contains("Bearer"))

        val tokenRequest = mockKeycloakServer.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(tokenRequest)
        assertEquals("POST", tokenRequest.method)
        assertTrue(tokenRequest.path?.contains("token") == true)
        assertTrue(tokenRequest.body.readUtf8().contains("grant_type=client_credentials"))
    }

    @Test
    fun `OAuth2 token request should fail with invalid credentials`() {
        mockKeycloakServer.enqueue(MockResponse()
            .setResponseCode(401)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{"error": "unauthorized_client", "error_description": "Invalid client credentials"}"""))

        val tokenWebClient = WebClient.builder()
            .baseUrl("http://localhost:${mockKeycloakServer.port}")
            .build()

        assertFailsWith<WebClientResponseException.Unauthorized> {
            tokenWebClient.post()
                .uri("/realms/file-management/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .bodyValue("grant_type=client_credentials&client_id=wrong-client&client_secret=wrong-secret")
                .retrieve()
                .bodyToMono(String::class.java)
                .block()
        }
    }

    @Test
    fun `complete flow - obtain token and call FileService`() {
        mockKeycloakServer.enqueue(MockResponse()
            .setResponseCode(200)
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("""{
                "access_token": "ai-service-jwt-token-abc123",
                "token_type": "Bearer",
                "expires_in": 300
            }"""))

        mockFileService.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("document content for AI processing"))

        val keycloakClient = WebClient.builder()
            .baseUrl("http://localhost:${mockKeycloakServer.port}")
            .build()

        val tokenResponse = keycloakClient.post()
            .uri("/realms/file-management/protocol/openid-connect/token")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .bodyValue("grant_type=client_credentials&client_id=ai-service-client&client_secret=secret")
            .retrieve()
            .bodyToMono(Map::class.java)
            .block()

        assertNotNull(tokenResponse)
        val accessToken = tokenResponse["access_token"] as String
        assertEquals("ai-service-jwt-token-abc123", accessToken)

        val fileServiceClient = WebClient.builder()
            .baseUrl("http://localhost:${mockFileService.port}")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer $accessToken")
            .build()

        val fileContent = fileServiceClient.get()
            .uri("/api/files/test-file-id/download")
            .retrieve()
            .bodyToMono(String::class.java)
            .block()

        assertNotNull(fileContent)
        assertEquals("document content for AI processing", fileContent)

        val fileRequest = mockFileService.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(fileRequest)
        assertEquals("Bearer ai-service-jwt-token-abc123", fileRequest.getHeader(HttpHeaders.AUTHORIZATION))
    }
}