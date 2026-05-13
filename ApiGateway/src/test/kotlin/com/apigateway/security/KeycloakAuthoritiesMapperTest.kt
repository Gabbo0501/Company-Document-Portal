package com.apigateway.security

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.OidcUserInfo
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority
import java.time.Instant

class KeycloakAuthoritiesMapperTest {

    private lateinit var converter: KeycloakRealmRoleConverter
    private lateinit var mapper: KeycloakAuthoritiesMapper

    @BeforeEach
    fun setup() {
        converter = mockk()
        mapper = KeycloakAuthoritiesMapper(converter)
    }

    @Test
    fun `always preserves the original authority`() {
        val original = SimpleGrantedAuthority("ROLE_SOMETHING")
        every { converter.convert(any()) } returns mutableSetOf()

        val result = mapper.mapAuthorities(listOf(original))
        assertThat(result).contains(original)
    }

    @Test
    fun `processes OidcUserAuthority idToken claims`() {
        val idTokenClaims = mapOf<String, Any>("realm_access" to mapOf("roles" to listOf("admin")))
        val idToken = OidcIdToken("token-value", Instant.now(), Instant.now().plusSeconds(60), idTokenClaims)
        val authority = OidcUserAuthority(idToken, null)

        val expectedAuthority = SimpleGrantedAuthority("ROLE_ADMIN")
        every { converter.convert(idTokenClaims) } returns mutableSetOf(expectedAuthority)

        val result = mapper.mapAuthorities(listOf(authority))
        assertThat(result).contains(expectedAuthority)
        verify { converter.convert(idTokenClaims) }
    }

    @Test
    fun `processes OidcUserAuthority userInfo claims when present`() {
        val idTokenClaims = mapOf<String, Any>("sub" to "user-123")
        val userInfoClaims = mapOf<String, Any>("realm_access" to mapOf("roles" to listOf("staff")))

        val idToken = OidcIdToken("token-value", Instant.now(), Instant.now().plusSeconds(60), idTokenClaims)
        val userInfo = OidcUserInfo(userInfoClaims)
        val authority = OidcUserAuthority(idToken, userInfo)

        every { converter.convert(idTokenClaims) } returns mutableSetOf()
        every { converter.convert(userInfoClaims) } returns mutableSetOf(SimpleGrantedAuthority("ROLE_STAFF"))

        val result = mapper.mapAuthorities(listOf(authority))
        assertThat(result.map { it.authority }).contains("ROLE_STAFF")
    }

    @Test
    fun `processes OAuth2UserAuthority attributes`() {
        val attributes = mapOf<String, Any>("realm_access" to mapOf("roles" to listOf("manager")))
        val authority = OAuth2UserAuthority(attributes)

        every { converter.convert(attributes) } returns mutableSetOf(SimpleGrantedAuthority("ROLE_MANAGER"))

        val result = mapper.mapAuthorities(listOf(authority))
        assertThat(result.map { it.authority }).contains("ROLE_MANAGER")
    }

    @Test
    fun `skips converter for plain GrantedAuthority types`() {
        val plain = SimpleGrantedAuthority("ROLE_PLAIN")
        // converter deve essere chiamato 0 volte
        val result = mapper.mapAuthorities(listOf(plain))
        verify(exactly = 0) { converter.convert(any()) }
        assertThat(result).contains(plain)
    }

    @Test
    fun `deduplicates roles merged from multiple sources`() {
        val idTokenClaims = mapOf<String, Any>("realm_access" to mapOf("roles" to listOf("admin")))
        val idToken = OidcIdToken("token-value", Instant.now(), Instant.now().plusSeconds(60), idTokenClaims)
        val authority = OidcUserAuthority(idToken, null)

        val adminAuthority = SimpleGrantedAuthority("ROLE_ADMIN")
        every { converter.convert(idTokenClaims) } returns mutableSetOf(adminAuthority)

        val result = mapper.mapAuthorities(listOf(authority, adminAuthority))
        assertThat(result.filter { it.authority == "ROLE_ADMIN" }).hasSize(1)
    }
}