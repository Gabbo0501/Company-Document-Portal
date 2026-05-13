package com.apigateway.security

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class KeycloakRealmRoleConverterTest {

    private lateinit var converter: KeycloakRealmRoleConverter

    @BeforeEach
    fun setup() {
        converter = KeycloakRealmRoleConverter()
    }

    @Nested
    inner class RealmRoles {

        @Test
        fun `converts realm roles to ROLE_ prefixed uppercase authorities`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("admin", "user")))
            val result = converter.convert(claims)
            val authorities = result.map { it.authority }
            assertThat(authorities).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_USER")
        }

        @Test
        fun `strips existing ROLE_ prefix before re-adding`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("ROLE_manager")))
            val result = converter.convert(claims)
            assertThat(result.map { it.authority }).containsExactly("ROLE_MANAGER")
        }

        @Test
        fun `replaces special characters with underscores`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("my-role.name")))
            val result = converter.convert(claims)
            assertThat(result.map { it.authority }).containsExactly("ROLE_MY_ROLE_NAME")
        }

        @Test
        fun `trims leading and trailing underscores from normalized role`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("-role-")))
            val result = converter.convert(claims)
            assertThat(result.map { it.authority }).containsExactly("ROLE_ROLE")
        }

        @Test
        fun `returns empty when realm_access is missing`() {
            val result = converter.convert(emptyMap())
            assertThat(result).isEmpty()
        }

        @Test
        fun `returns empty when realm_access roles list is missing`() {
            val claims = mapOf("realm_access" to mapOf<String, Any>())
            val result = converter.convert(claims)
            assertThat(result).isEmpty()
        }

        @Test
        fun `ignores null entries in roles list`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("admin", null)))
            val result = converter.convert(claims)
            assertThat(result.map { it.authority }).containsExactly("ROLE_ADMIN")
        }

        @Test
        fun `returns empty when realm_access is wrong type`() {
            val claims = mapOf("realm_access" to "not-a-map")
            val result = converter.convert(claims)
            assertThat(result).isEmpty()
        }
    }

    @Nested
    inner class ResourceRoles {

        @Test
        fun `converts gateway-client resource roles`() {
            val claims = mapOf(
                "resource_access" to mapOf(
                    "gateway-client" to mapOf("roles" to listOf("staff"))
                )
            )
            val result = converter.convert(claims)
            assertThat(result.map { it.authority }).containsExactly("ROLE_STAFF")
        }

        @Test
        fun `ignores other client IDs in resource_access`() {
            val claims = mapOf(
                "resource_access" to mapOf(
                    "other-client" to mapOf("roles" to listOf("admin"))
                )
            )
            val result = converter.convert(claims)
            assertThat(result).isEmpty()
        }

        @Test
        fun `returns empty when resource_access is missing`() {
            val result = converter.convert(emptyMap())
            assertThat(result).isEmpty()
        }
    }

    @Nested
    inner class CombinedRoles {

        @Test
        fun `merges realm and resource roles without duplicates`() {
            val claims = mapOf(
                "realm_access" to mapOf("roles" to listOf("admin")),
                "resource_access" to mapOf(
                    "gateway-client" to mapOf("roles" to listOf("admin", "staff"))
                )
            )
            val result = converter.convert(claims)
            val authorities = result.map { it.authority }
            assertThat(authorities).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_STAFF")
        }

        @Test
        fun `filters out blank roles after normalization`() {
            val claims = mapOf("realm_access" to mapOf("roles" to listOf("   ", "---")))
            val result = converter.convert(claims)
            // "   " → trimmed blank → filtered; "---" → after replaceRegex → trimmed → blank
            assertThat(result).isEmpty()
        }
    }
}