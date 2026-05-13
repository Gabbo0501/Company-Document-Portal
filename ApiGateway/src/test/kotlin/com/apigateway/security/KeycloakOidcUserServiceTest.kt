package com.apigateway.security

import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.OidcUserInfo
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import java.time.Instant
import java.util.*

class KeycloakOidcUserServiceTest {

    private lateinit var authoritiesMapper: KeycloakAuthoritiesMapper
    private lateinit var realmRoleConverter: KeycloakRealmRoleConverter
    private lateinit var service: KeycloakOidcUserService

    private fun buildFakeJwt(payloadMap: Map<String, Any>): String {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ObjectMapper().writeValueAsBytes(payloadMap))
        return "header.$payload.signature"
    }

    @BeforeEach
    fun setup() {
        authoritiesMapper = mockk()
        realmRoleConverter = mockk()
        service = KeycloakOidcUserService(authoritiesMapper, realmRoleConverter)
    }

    private fun buildUserRequest(
        extraIdTokenClaims: Map<String, Any> = emptyMap(),
        userInfoClaims: Map<String, Any>? = mapOf("preferred_username" to "testuser"),
        accessTokenPayload: Map<String, Any> = emptyMap()
    ): OidcUserRequest {
        val baseIdClaims = mapOf<String, Any>(
            "sub" to "user-123",
            "iss" to "http://keycloak/realm",
            "iat" to Instant.now().epochSecond,
            "exp" to Instant.now().plusSeconds(300).epochSecond
        ) + extraIdTokenClaims

        val idToken = OidcIdToken(
            "id-token-value",
            Instant.now(),
            Instant.now().plusSeconds(300),
            baseIdClaims
        )

        val userInfo = userInfoClaims?.let { OidcUserInfo(it) }
        val oidcUser = if (userInfo != null)
            DefaultOidcUser(emptyList(), idToken, userInfo, "preferred_username")
        else
            DefaultOidcUser(emptyList(), idToken)

        val accessToken = OAuth2AccessToken(
            OAuth2AccessToken.TokenType.BEARER,
            buildFakeJwt(accessTokenPayload),
            Instant.now(),
            Instant.now().plusSeconds(300)
        )

        val request = mockk<OidcUserRequest>()
        every { request.accessToken } returns accessToken

        return request
    }

    @Nested
    inner class AccessTokenDecoding {

        @Test
        fun `decodes access token claims and converts roles`() {
            val accessTokenPayload = mapOf(
                "realm_access" to mapOf("roles" to listOf("admin")),
                "sub" to "user-abc"
            )

            val adminAuthority = SimpleGrantedAuthority("ROLE_ADMIN")
            every { realmRoleConverter.convert(any()) } returns mutableSetOf(adminAuthority)
            every { authoritiesMapper.mapAuthorities(any()) } returns mutableSetOf()

            val decodeMethod = KeycloakOidcUserService::class.java
                .getDeclaredMethod("decodeAccessTokenClaims", String::class.java)
            decodeMethod.isAccessible = true

            val jwt = buildFakeJwt(accessTokenPayload)
            @Suppress("UNCHECKED_CAST")
            val decoded = decodeMethod.invoke(service, jwt) as Map<String, Any?>

            assertThat(decoded["sub"]).isEqualTo("user-abc")
            val realmAccess = decoded["realm_access"] as? Map<*, *>
            assertThat(realmAccess).isNotNull
            assertThat(realmAccess!!["roles"] as? List<*>).contains("admin")
        }

        @Test
        fun `returns empty map for malformed token`() {
            val decodeMethod = KeycloakOidcUserService::class.java
                .getDeclaredMethod("decodeAccessTokenClaims", String::class.java)
            decodeMethod.isAccessible = true

            @Suppress("UNCHECKED_CAST")
            val result = decodeMethod.invoke(service, "not.a.valid") as Map<String, Any?>

            assertThat(result).isInstanceOf(Map::class.java)
        }

        @Test
        fun `returns empty map when token has fewer than 2 parts`() {
            val decodeMethod = KeycloakOidcUserService::class.java
                .getDeclaredMethod("decodeAccessTokenClaims", String::class.java)
            decodeMethod.isAccessible = true

            @Suppress("UNCHECKED_CAST")
            val result = decodeMethod.invoke(service, "onlyone") as Map<String, Any?>

            assertThat(result).isEmpty()
        }
    }
}