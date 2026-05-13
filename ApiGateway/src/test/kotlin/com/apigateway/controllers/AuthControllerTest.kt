package com.apigateway.controllers

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import java.security.Principal

class AuthControllerTest {

    private val issuerUri = "http://keycloak/realms/myrealm"
    private lateinit var controller: AuthController

    @BeforeEach
    fun setup() {
        controller = AuthController(issuerUri)
    }

    private fun buildToken(
        attributes: Map<String, Any>,
        authorities: List<String> = emptyList()
    ): OAuth2AuthenticationToken {
        val grantedAuthorities = authorities.map { SimpleGrantedAuthority(it) }
        val user = DefaultOAuth2User(grantedAuthorities, attributes, "sub")
        return OAuth2AuthenticationToken(user, grantedAuthorities, "keycloak")
    }

    @Nested
    inner class RoleResolution {

        @Test
        fun `resolves admin from realm_access roles`() {
            val token = buildToken(
                mapOf(
                    "sub" to "u1",
                    "realm_access" to mapOf("roles" to listOf("admin")),
                    "resource_access" to emptyMap<String, Any>()
                )
            )
            val result = controller.getUserInfo(token)
            assertThat(result["role"]).isEqualTo("admin")
        }

        @Test
        fun `resolves manager from realm_access roles`() {
            val token = buildToken(
                mapOf(
                    "sub" to "u2",
                    "realm_access" to mapOf("roles" to listOf("manager"))
                )
            )
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("manager")
        }

        @Test
        fun `resolves staff from realm_access roles`() {
            val token = buildToken(
                mapOf(
                    "sub" to "u3",
                    "realm_access" to mapOf("roles" to listOf("staff"))
                )
            )
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("staff")
        }

        @Test
        fun `resolves admin from gateway-client resource_access`() {
            val token = buildToken(
                mapOf(
                    "sub" to "u4",
                    "resource_access" to mapOf("gateway-client" to mapOf("roles" to listOf("admin")))
                )
            )
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("admin")
        }

        @Test
        fun `resolves admin from Spring authorities`() {
            val token = buildToken(
                mapOf("sub" to "u5"),
                authorities = listOf("ROLE_ADMIN")
            )
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("admin")
        }

        @Test
        fun `falls back to user role when no matching role found`() {
            val token = buildToken(mapOf("sub" to "u6", "preferred_username" to "johndoe"))
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("user")
        }

        @Test
        fun `resolves admin from preferred_username as fallback`() {
            val token = buildToken(mapOf("sub" to "u7", "preferred_username" to "admin_john"))
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("admin")
        }

        @Test
        fun `resolves manager from preferred_username as fallback`() {
            val token = buildToken(mapOf("sub" to "u8", "preferred_username" to "manager_anna"))
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("manager")
        }

        @Test
        fun `resolves staff from preferred_username as fallback`() {
            val token = buildToken(mapOf("sub" to "u9", "preferred_username" to "staff_bob"))
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("staff")
        }

        @Test
        fun `admin takes priority over manager when both present`() {
            val token = buildToken(
                mapOf(
                    "sub" to "u10",
                    "realm_access" to mapOf("roles" to listOf("manager", "admin"))
                )
            )
            assertThat(controller.getUserInfo(token)["role"]).isEqualTo("admin")
        }
    }

    @Nested
    inner class ResponseStructure {

        @Test
        fun `response contains all expected fields`() {
            val token = buildToken(
                mapOf(
                    "sub" to "sub-123",
                    "email" to "test@example.com",
                    "name" to "Test User",
                    "preferred_username" to "testuser"
                )
            )
            val result = controller.getUserInfo(token)
            assertThat(result).containsKeys("id", "sub", "email", "fullName", "preferred_username", "role")
            assertThat(result["id"]).isEqualTo("sub-123")
            assertThat(result["email"]).isEqualTo("test@example.com")
            assertThat(result["fullName"]).isEqualTo("Test User")
        }

        @Test
        fun `returns anonymous when principal is null`() {
            val result = controller.getUserInfo(null)
            assertThat(result["username"]).isEqualTo("Anonymous")
        }

        @Test
        fun `returns principal name when not OAuth2AuthenticationToken`() {
            val principal = mockk<Principal>()
            every { principal.name } returns "basic-user"
            val result = controller.getUserInfo(principal)
            assertThat(result["username"]).isEqualTo("basic-user")
        }
    }

    @Nested
    inner class Logout {

        @Test
        fun `logout returns redirect string with issuer URI`() {
            val request = mockk<jakarta.servlet.http.HttpServletRequest>(relaxed = true)
            val result = controller.logout(request)
            assertThat(result).startsWith("redirect:$issuerUri")
            assertThat(result).contains("post_logout_redirect_uri")
        }
    }
}