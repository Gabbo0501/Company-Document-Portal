package com.tusuploaderservice.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.web.client.RestClientException
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse

class KeycloakTokenServiceUnitTest {

    private lateinit var keycloakTokenService: KeycloakTokenService
    private lateinit var mockWebServer: MockWebServer

    @BeforeEach
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        val tokenUri = mockWebServer.url("/token").toString()
        keycloakTokenService = KeycloakTokenService("test-client", "test-secret", tokenUri)
    }

    @AfterEach
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `getAccessToken successfully returns token on 200 OK`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("{\"access_token\": \"mock_token\", \"expires_in\": 300}")
                .addHeader("Content-Type", "application/json")
        )

        val token = keycloakTokenService.getAccessToken()

        assertEquals("mock_token", token)

        val request = mockWebServer.takeRequest()
        assertEquals("/token", request.path)
        assertEquals("POST", request.method)
    }

    @Test
    fun `getAccessToken throws RestClientException on non-200 status`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("{\"error\": \"unauthorized\"}")
                .addHeader("Content-Type", "application/json")
        )

        assertThrows(RestClientException::class.java) {
            keycloakTokenService.getAccessToken()
        }
    }

    @Test
    fun `getAccessToken throws RestClientException when token is missing from body`() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("{}")
                .addHeader("Content-Type", "application/json")
        )

        assertThrows(RestClientException::class.java) {
            keycloakTokenService.getAccessToken()
        }
    }

    @Test
    fun `getAccessToken throws RestClientException on network failure`() {
        mockWebServer.shutdown()

        assertThrows(RestClientException::class.java) {
            keycloakTokenService.getAccessToken()
        }
    }
}