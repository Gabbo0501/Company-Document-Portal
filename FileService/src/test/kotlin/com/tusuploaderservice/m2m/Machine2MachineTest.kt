package com.tusuploaderservice.m2m

import com.tusuploaderservice.services.KeycloakTokenService
import com.tusuploaderservice.services.UserDetailServiceClient
import org.springframework.web.client.RestClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class Machine2MachineTest {

    private lateinit var authServer: MockWebServer
    private lateinit var userServiceServer: MockWebServer

    @BeforeEach
    fun setUp() {
        authServer = MockWebServer()
        userServiceServer = MockWebServer()
        authServer.start()
        userServiceServer.start()
    }

    @AfterEach
    fun tearDown() {
        authServer.shutdown()
        userServiceServer.shutdown()
    }

    @Test
    fun `FileService cannot call UserDetailService without a valid client credentials token - token endpoint 401`() {
        authServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"invalid_client"}""")
        )

        val tokenService = KeycloakTokenService(
            clientId = "file-service",
            clientSecret = "WRONG",
            tokenUri = authServer.url("/").toString().removeSuffix("/")
        )
        val client = UserDetailServiceClient(
            userDetailServiceUrl = userServiceServer.url("/").toString().removeSuffix("/"),
            restClientBuilder = RestClient.builder(),
            keycloakTokenService = tokenService
        )

        val userId = UUID.randomUUID()
        val res = client.getUserById(userId)

        assertNull(res, "Senza token valido, la chiamata al UserDetailService deve fallire (ritorna null).")
        assertEquals(1, authServer.requestCount, "Deve essere stata tentata solo la richiesta di token.")
        assertEquals(0, userServiceServer.requestCount, "Non deve partire alcuna chiamata al UserDetailService senza token valido.")
    }

    @Test
    fun `FileService cannot call UserDetailService without a valid client credentials token - missing access_token in response`() {
        authServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"token_type":"Bearer","expires_in":300}""")
        )

        val tokenService = KeycloakTokenService(
            clientId = "file-service",
            clientSecret = "SOMESECRET",
            tokenUri = authServer.url("/").toString().removeSuffix("/")
        )
        val client = UserDetailServiceClient(
            userDetailServiceUrl = userServiceServer.url("/").toString().removeSuffix("/"),
            restClientBuilder = RestClient.builder(),
            keycloakTokenService = tokenService
        )

        val userId = UUID.randomUUID()
        val res = client.getUserById(userId)

        assertNull(res, "Se manca access_token, non deve essere possibile chiamare il servizio utenti.")
        assertEquals(1, authServer.requestCount)
        assertEquals(0, userServiceServer.requestCount, "Senza access_token non deve partire la chiamata al UserDetailService.")
    }

    @Test
    fun `FileService can call UserDetailService only after obtaining a valid client credentials token`() {
        authServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"VALID_TOKEN","token_type":"Bearer","expires_in":300}""")
        )

        val userId = UUID.randomUUID()
        userServiceServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "id":"$userId",
                      "email":"user@example.com",
                      "role": "STAFF",
                      "department":"Engineering",
                      "fullName":"Test User",
                      "deleted":false
                    }
                    """.trimIndent()
                )
        )

        val tokenService = KeycloakTokenService(
            clientId = "file-service",
            clientSecret = "CORRECT",
            tokenUri = authServer.url("/").toString().removeSuffix("/")
        )
        val client = UserDetailServiceClient(
            userDetailServiceUrl = userServiceServer.url("/").toString().removeSuffix("/"),
            restClientBuilder = RestClient.builder(),
            keycloakTokenService = tokenService
        )

        val res = client.getUserById(userId)

        assertNotNull(res)
        assertEquals(userId, res!!.id)

        assertEquals(1, authServer.requestCount)
        assertEquals(1, userServiceServer.requestCount)

        val recordedUserReq = userServiceServer.takeRequest()
        val authHeader = recordedUserReq.getHeader("Authorization")
        assertEquals("Bearer VALID_TOKEN", authHeader, "La chiamata M2M deve includere il Bearer token ottenuto via client_credentials.")
    }
}