package com.userdetailservice.services

import io.mockk.*
import jakarta.ws.rs.core.Response
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.keycloak.admin.client.Keycloak
import org.keycloak.admin.client.resource.RealmResource
import org.keycloak.admin.client.resource.UsersResource
import org.keycloak.admin.client.resource.UserResource
import org.keycloak.admin.client.resource.RolesResource
import org.keycloak.admin.client.resource.RoleMappingResource
import org.keycloak.admin.client.resource.RoleScopeResource
import org.keycloak.representations.idm.RoleRepresentation
import org.keycloak.representations.idm.UserRepresentation
import org.springframework.test.util.ReflectionTestUtils
import java.net.URI

class KeycloakAdminServiceUnitTest {

    private lateinit var keycloak: Keycloak
    private lateinit var realmResource: RealmResource
    private lateinit var usersResource: UsersResource
    private lateinit var userResource: UserResource
    private lateinit var rolesResource: RolesResource
    private lateinit var roleMappingResource: RoleMappingResource
    private lateinit var roleScopeResource: RoleScopeResource
    private lateinit var keycloakAdminService: KeycloakAdminService

    private val realm = "test-realm"

    @BeforeEach
    fun setup() {
        keycloak = mockk()
        realmResource = mockk()
        usersResource = mockk()
        userResource = mockk()
        rolesResource = mockk()
        roleMappingResource = mockk()
        roleScopeResource = mockk()

        every { keycloak.realm(realm) } returns realmResource
        every { realmResource.users() } returns usersResource
        every { realmResource.roles() } returns rolesResource

        keycloakAdminService = KeycloakAdminService(keycloak)
        ReflectionTestUtils.setField(keycloakAdminService, "realm", realm)
    }

    @Test
    fun `createUser should return userId when successful`() {
        val response = mockk<Response>()
        every { response.status } returns 201
        every { response.location } returns URI.create("http://localhost/auth/admin/realms/test-realm/users/12345")
        every { response.close() } just runs

        every { usersResource.create(any()) } returns response
        every { usersResource.get("12345") } returns userResource
        every { userResource.roles() } returns roleMappingResource
        every { roleMappingResource.realmLevel() } returns roleScopeResource
        every { roleScopeResource.add(any()) } just runs

        val roleRep = RoleRepresentation()
        roleRep.name = "staff"
        every { rolesResource.get("staff").toRepresentation() } returns roleRep

        val result = keycloakAdminService.createUser(
            username = "testuser",
            email = "test@example.com",
            password = "password",
            firstName = "Test",
            lastName = "User",
            role = "staff"
        )

        assertEquals("12345", result)
        verify(exactly = 1) { usersResource.create(any()) }
        verify(exactly = 1) { roleScopeResource.add(any()) }
    }

    @Test
    fun `createUser should throw RuntimeException when status is not 201`() {
        val response = mockk<Response>()
        every { response.status } returns 400
        every { response.readEntity(String::class.java) } returns "Bad Request"
        every { response.close() } just runs

        every { usersResource.create(any()) } returns response

        val exception = assertThrows<RuntimeException> {
            keycloakAdminService.createUser(
                username = "testuser",
                email = "test@example.com",
                password = "password",
                firstName = "Test",
                lastName = "User"
            )
        }

        assertTrue(exception.cause!!.message!!.contains("400"))
    }

    @Test
    fun `deleteUser should return true when successful`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        val response = mockk<Response>()
        every { response.status } returns 204
        every { response.close() } just runs
        every { usersResource.delete("12345") } returns response

        val result = keycloakAdminService.deleteUser("testuser")
        assertTrue(result)
        verify(exactly = 1) { usersResource.delete("12345") }
    }

    @Test
    fun `updateUserRole should update roles`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.roles() } returns roleMappingResource
        every { roleMappingResource.realmLevel() } returns roleScopeResource

        val oldRole = RoleRepresentation().apply { name = "staff" }
        every { roleScopeResource.listEffective() } returns listOf(oldRole)
        every { roleScopeResource.remove(any()) } just runs

        val newRole = RoleRepresentation().apply { name = "admin" }
        every { rolesResource.get("admin").toRepresentation() } returns newRole
        every { roleScopeResource.add(any()) } just runs

        val result = keycloakAdminService.updateUserRole("testuser", "admin")
        assertTrue(result)

        verify(exactly = 1) { roleScopeResource.remove(listOf(oldRole)) }
        verify(exactly = 1) { roleScopeResource.add(listOf(newRole)) }
    }

    @Test
    fun `updateUserPassword should reset password`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.resetPassword(any()) } just runs

        val result = keycloakAdminService.updateUserPassword("testuser", "newpwd")
        assertTrue(result)
        verify(exactly = 1) { userResource.resetPassword(any()) }
    }

    @Test
    fun `updateUserEmail should update email`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.toRepresentation() } returns userRep
        every { userResource.update(any()) } just runs

        val result = keycloakAdminService.updateUserEmail("testuser", "new@example.com")
        assertTrue(result)
        verify(exactly = 1) { userResource.update(userRep) }
    }

    @Test
    fun `deleteUser should return false when user not found`() {
        every { usersResource.search("nonexistent", true) } returns emptyList()

        val result = keycloakAdminService.deleteUser("nonexistent")
        assertFalse(result)
    }

    @Test
    fun `updateUserRole should return false when user not found`() {
        every { usersResource.search("nonexistent", true) } returns emptyList()

        val result = keycloakAdminService.updateUserRole("nonexistent", "admin")
        assertFalse(result)
    }

    @Test
    fun `updateUserPassword should return false when user not found`() {
        every { usersResource.search("nonexistent", true) } returns emptyList()

        val result = keycloakAdminService.updateUserPassword("nonexistent", "newpwd")
        assertFalse(result)
    }

    @Test
    fun `updateUserEmail should return false when user not found`() {
        every { usersResource.search("nonexistent", true) } returns emptyList()

        val result = keycloakAdminService.updateUserEmail("nonexistent", "new@example.com")
        assertFalse(result)
    }

    @Test
    fun `createUser should return null when user already exists (409)`() {
        val response = mockk<Response>()
        every { response.status } returns 409
        every { response.close() } just runs

        every { usersResource.create(any()) } returns response

        val result = keycloakAdminService.createUser(
            username = "existing",
            email = "existing@example.com",
            password = "password",
            firstName = "Existing",
            lastName = "User"
        )

        assertNull(result)
    }

    @Test
    fun `deleteUser should throw exception when delete fails`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.delete("12345") } throws Exception("Delete failed")

        val exception = assertThrows<RuntimeException> {
            keycloakAdminService.deleteUser("testuser")
        }

        assertTrue(exception.message!!.contains("Failed to delete user from Keycloak"))
    }

    @Test
    fun `updateUserPassword should throw exception when reset fails`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.resetPassword(any()) } throws Exception("Reset failed")

        val exception = assertThrows<RuntimeException> {
            keycloakAdminService.updateUserPassword("testuser", "newpwd")
        }

        assertTrue(exception.message!!.contains("Failed to update password in Keycloak"))
    }

    @Test
    fun `updateUserRole should remove old roles before adding new ones`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.roles() } returns roleMappingResource
        every { roleMappingResource.realmLevel() } returns roleScopeResource

        val staffRole = RoleRepresentation().apply { name = "staff" }
        val managerRole = RoleRepresentation().apply { name = "manager" }
        every { roleScopeResource.listEffective() } returns listOf(staffRole, managerRole)
        every { roleScopeResource.remove(any()) } just runs

        val adminRole = RoleRepresentation().apply { name = "admin" }
        every { rolesResource.get("admin").toRepresentation() } returns adminRole
        every { roleScopeResource.add(any()) } just runs

        val result = keycloakAdminService.updateUserRole("testuser", "admin")
        assertTrue(result)

        // Verify that both old roles were removed
        verify(exactly = 1) { roleScopeResource.remove(any()) }
        verify(exactly = 1) { roleScopeResource.add(listOf(adminRole)) }
    }

    @Test
    fun `createUser should handle special characters in username`() {
        val response = mockk<Response>()
        every { response.status } returns 201
        every { response.location } returns URI.create("http://localhost/auth/admin/realms/test-realm/users/special-123")
        every { response.close() } just runs

        every { usersResource.create(any()) } returns response
        every { usersResource.get("special-123") } returns userResource
        every { userResource.roles() } returns roleMappingResource
        every { roleMappingResource.realmLevel() } returns roleScopeResource
        every { roleScopeResource.add(any()) } just runs

        val roleRep = RoleRepresentation()
        roleRep.name = "staff"
        every { rolesResource.get("staff").toRepresentation() } returns roleRep

        val result = keycloakAdminService.createUser(
            username = "user.name+tag",
            email = "user.name+tag@example.com",
            password = "password",
            firstName = "User",
            lastName = "Name",
            role = "staff"
        )

        assertEquals("special-123", result)
    }

    @Test
    fun `updateUserEmail should handle email with plus addressing`() {
        val userRep = UserRepresentation().apply { id = "12345"; username = "testuser" }
        every { usersResource.search("testuser", true) } returns listOf(userRep)
        every { usersResource.get("12345") } returns userResource
        every { userResource.toRepresentation() } returns userRep
        every { userResource.update(any()) } just runs

        val result = keycloakAdminService.updateUserEmail("testuser", "user+tag@example.com")
        assertTrue(result)
    }

    @Test
    fun `deleteUser should handle user with special characters in username`() {
        val userRep = UserRepresentation().apply { id = "special-id"; username = "user.name+tag" }
        every { usersResource.search("user.name+tag", true) } returns listOf(userRep)
        val response = mockk<Response>()
        every { response.status } returns 204
        every { response.close() } just runs
        every { usersResource.delete("special-id") } returns response

        val result = keycloakAdminService.deleteUser("user.name+tag")
        assertTrue(result)
    }
}
