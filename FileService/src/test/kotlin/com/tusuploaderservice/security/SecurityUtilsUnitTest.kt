package com.tusuploaderservice.security

import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.services.UserDetailServiceClient
import org.springframework.security.access.AccessDeniedException
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.util.UUID

class SecurityUtilsUnitTest {

    private val userDetailServiceClient: UserDetailServiceClient = mockk(relaxed = true)

    @AfterEach
    fun tearDown() {
        TestSecurityContext.clear()
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `getCurrentUserId throws AccessDenied when authentication is null`() {
        SecurityContextHolder.clearContext()

        assertThrows(AccessDeniedException::class.java) {
            getCurrentUserId()
        }
    }

    @Test
    fun `getCurrentUserId returns sub claim from JWT`() {
        val userId = UUID.randomUUID().toString()

        TestSecurityContext.setUser(userId, roles = listOf("ADMIN"))

        assertEquals(userId, getCurrentUserId())
    }

    @Test
    fun `getCurrentUserId returns username when principal is UserDetails`() {
        val userDetails = object : UserDetails {
            override fun getAuthorities() = listOf(SimpleGrantedAuthority("ROLE_ADMIN"))
            override fun getPassword() = ""
            override fun getUsername() = "user-not-jwt"
            override fun isAccountNonExpired() = true
            override fun isAccountNonLocked() = true
            override fun isCredentialsNonExpired() = true
            override fun isEnabled() = true
        }

        val auth = org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            userDetails,
            null,
            userDetails.authorities
        )
        SecurityContextHolder.getContext().authentication = auth

        assertEquals("user-not-jwt", getCurrentUserId())
    }

    @Test
    fun `getCurrentUserRoles strips ROLE_ prefix and uppercases`() {
        val userId = UUID.randomUUID().toString()

        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", userId)
            .claim("realm_access", mapOf("roles" to listOf("admin", "manager")))
            .build()

        val authorities = listOf(
            SimpleGrantedAuthority("ROLE_admin"),
            SimpleGrantedAuthority("ROLE_MANAGER")
        )

        SecurityContextHolder.getContext().authentication = JwtAuthenticationToken(jwt, authorities)

        val roles = getCurrentUserRoles()

        assertTrue(roles.contains("ADMIN"))
        assertTrue(roles.contains("MANAGER"))
    }

    @Test
    fun `getCurrentUserDepartment returns null when unauthenticated`() {
        SecurityContextHolder.clearContext()

        val dept = getCurrentUserDepartment(userDetailServiceClient)

        assertNull(dept)
    }

    @Test
    fun `getCurrentUserDepartment returns null when UUID parsing fails`() {
        val invalidId = "not-a-uuid"
        TestSecurityContext.setUser(userId = invalidId, roles = listOf("ADMIN"))

        val dept = getCurrentUserDepartment(userDetailServiceClient)

        assertNull(dept)
    }

    @Test
    fun `getCurrentUserDepartment returns department when user service returns user`() {
        val userIdUuid = UUID.randomUUID()
        val dept = "Engineering"

        TestSecurityContext.setUser(userId = userIdUuid.toString(), roles = listOf("ADMIN"))

        every { userDetailServiceClient.getUserById(userIdUuid) } returns
            com.tusuploaderservice.dtos.UserDTO(
                id = userIdUuid,
                email = "t@test.com",
                department = dept,
                organization = "Test Org",
                fullName = "Test",
                deleted = false,
                role = Role.STAFF
            )

        val resolved = getCurrentUserDepartment(userDetailServiceClient)

        assertEquals(dept, resolved)
    }

    @Test
    fun `getCurrentUserDepartment returns null when user service throws`() {
        val userIdUuid = UUID.randomUUID()

        TestSecurityContext.setUser(userId = userIdUuid.toString(), roles = listOf("ADMIN"))

        every { userDetailServiceClient.getUserById(userIdUuid) } throws RuntimeException("boom")

        val resolved = getCurrentUserDepartment(userDetailServiceClient)

        assertNull(resolved)
    }
}
