package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.dtos.UserDTO
import io.mockk.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.client.RestClient
import java.util.*

class UserDetailServiceClientUnitTest {
    private lateinit var restClient: RestClient
    private lateinit var keycloakTokenService: KeycloakTokenService
    private lateinit var userDetailServiceClient: UserDetailServiceClient

    @BeforeEach
    fun setup() {
        keycloakTokenService = KeycloakTokenService(
            clientId = "test-client",
            clientSecret = "test-secret",
            tokenUri = "http://localhost:8080/token"
        )
        userDetailServiceClient = spyk(UserDetailServiceClient(
            userDetailServiceUrl = "http://localhost:8081",
            restClientBuilder = RestClient.builder(),
            keycloakTokenService = keycloakTokenService
        ))
    }

    @Test
    fun `userExists returns true if user found`() {
        val userId = UUID.randomUUID()
        every { userDetailServiceClient.getUserById(userId) } returns UserDTO(
            id = userId,
            email = "test@test.com",
            role = Role.STAFF,
            fullName = "test",
            department = "Engineering",
            organization = "Test Org",
            deleted = false
        )
        assertTrue(userDetailServiceClient.userExists(userId))
    }

    @Test
    fun `userExists returns false if user not found`() {
        val userId = UUID.randomUUID()
        every { userDetailServiceClient.getUserById(userId) } returns null
        assertFalse(userDetailServiceClient.userExists(userId))
    }
}
