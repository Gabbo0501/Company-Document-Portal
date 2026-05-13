package com.userdetailservice.dtos

import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class DTOsUnitTest {

    @Test
    fun `CreateUserDTO should create with all fields`() {
        // Given & When
        val dto = CreateUserDTO(
            fullName = "John Doe",
            email = "john@example.com",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER,
            department = "IT",
            storageQuota = 1000000L,
            notes = "Test notes"
        )

        // Then
        assertEquals("John Doe", dto.fullName)
        assertEquals("john@example.com", dto.email)
        assertEquals("Test Org", dto.organization)
        assertEquals(Role.MANAGER, dto.role)
        assertEquals("IT", dto.department)
        assertEquals(1000000L, dto.storageQuota)
        assertEquals("Test notes", dto.notes)
    }

    @Test
    fun `CreateUserDTO should create with only required fields`() {
        // Given & When
        val dto = CreateUserDTO(
            fullName = "Jane Doe",
            email = "jane@example.com",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        // Then
        assertEquals("Jane Doe", dto.fullName)
        assertEquals("jane@example.com", dto.email)
        assertEquals("", dto.username)
        assertEquals("", dto.organization)
        assertEquals(Role.STAFF, dto.role)
        assertNull(dto.department)
        assertNull(dto.storageQuota)
        assertNull(dto.notes)
    }

    @Test
    fun `UpdateUserDTO should create with all fields`() {
        // Given & When
        val dto = UpdateUserDTO(
            fullName = "Updated Name",
            email = "updated@example.com",
            organization = "New Org",
            role = Role.ADMIN,
            department = "HR",
            storageQuota = 2000000L,
            notes = "Updated notes"
        )

        // Then
        assertEquals("Updated Name", dto.fullName)
        assertEquals("updated@example.com", dto.email)
        assertEquals("New Org", dto.organization)
        assertEquals(Role.ADMIN, dto.role)
        assertEquals("HR", dto.department)
        assertEquals(2000000L, dto.storageQuota)
        assertEquals("Updated notes", dto.notes)
    }

    @Test
    fun `UpdateUserDTO should create with partial fields`() {
        // Given & When
        val dto = UpdateUserDTO(
            fullName = "Partial Update",
            notes = "Only these fields"
        )

        // Then
        assertEquals("Partial Update", dto.fullName)
        assertNull(dto.email)
        assertNull(dto.organization)
        assertNull(dto.role)
        assertNull(dto.department)
        assertNull(dto.storageQuota)
        assertEquals("Only these fields", dto.notes)
    }

    @Test
    fun `UpdateUserDTO should create empty`() {
        // Given & When
        val dto = UpdateUserDTO()

        // Then
        assertNull(dto.fullName)
        assertNull(dto.email)
        assertNull(dto.organization)
        assertNull(dto.role)
        assertNull(dto.department)
        assertNull(dto.storageQuota)
        assertNull(dto.notes)
    }

    @Test
    fun `UserDTO should contain all user information`() {
        // Given
        val id = UUID.randomUUID()
        val now = Instant.now()

        // When
        val dto = UserDTO(
            id = id,
            fullName = "Test User",
            email = "test@example.com",
            username = "test.user",
            organization = "Test Org",
            role = Role.MANAGER,
            department = "IT",
            storageQuota = 1000000L,
            notes = "Test notes",
            createdAt = now,
            updatedAt = now
        )

        // Then
        assertEquals(id, dto.id)
        assertEquals("Test User", dto.fullName)
        assertEquals("test@example.com", dto.email)
        assertEquals("Test Org", dto.organization)
        assertEquals(Role.MANAGER, dto.role)
        assertEquals("IT", dto.department)
        assertEquals(1000000L, dto.storageQuota)
        assertEquals("Test notes", dto.notes)
        assertEquals(now, dto.createdAt)
        assertEquals(now, dto.updatedAt)
    }

    @Test
    fun `UserDTO should handle null optional fields`() {
        // Given
        val id = UUID.randomUUID()

        // When
        val dto = UserDTO(
            id = id,
            fullName = "Minimal User",
            email = "minimal@example.com",
            username = "minimal.user",
            organization = null,
            role = Role.STAFF,
            department = null,
            storageQuota = null,
            notes = null,
            createdAt = null,
            updatedAt = null
        )

        // Then
        assertEquals(id, dto.id)
        assertEquals("Minimal User", dto.fullName)
        assertEquals("minimal@example.com", dto.email)
        assertNull(dto.organization)
        assertEquals(Role.STAFF, dto.role)
        assertNull(dto.department)
        assertNull(dto.storageQuota)
        assertNull(dto.notes)
        assertNull(dto.createdAt)
        assertNull(dto.updatedAt)
    }

    @Test
    fun `User toDTO should map all fields correctly`() {
        // Given
        val userId = UUID.randomUUID()
        val now = Instant.now()
        val user = User(
            id = userId,
            fullName = "Test User",
            email = "test@example.com",
            role = Role.MANAGER,
            organization = "Test Org",
            department = "IT",
            storageQuota = 1000000L,
            notes = "Test notes",
            deleted = false
        )

        // When
        val dto = user.toDTO()

        // Then
        assertEquals(userId, dto.id)
        assertEquals("Test User", dto.fullName)
        assertEquals("test@example.com", dto.email)
        assertEquals("Test Org", dto.organization)
        assertEquals(Role.MANAGER, dto.role)
        assertEquals("IT", dto.department)
        assertEquals(1000000L, dto.storageQuota)
        assertEquals("Test notes", dto.notes)
    }

    @Test
    fun `CreateUserDTO toEntity should convert to User entity`() {
        // Given
        val dto = CreateUserDTO(
            fullName = "New User",
            email = "new@example.com",
            password = "SecurePass123!",
            organization = "New Org",
            role = Role.ADMIN,
            department = "HR",
            storageQuota = 5000000L,
            notes = "New user notes"
        )

        // When
        val user = dto.toEntity()

        // Then
        assertEquals("New User", user.fullName)
        assertEquals("new@example.com", user.email)
        assertEquals("New Org", user.organization)
        assertEquals(Role.ADMIN, user.role)
        assertEquals("HR", user.department)
        assertEquals(5000000L, user.storageQuota)
        assertEquals("New user notes", user.notes)
        assertEquals(false, user.deleted)
    }

    @Test
    fun `UpdateUserDTO applyTo should update all specified fields`() {
        // Given
        val user = User(
            id = UUID.randomUUID(),
            fullName = "Original Name",
            email = "original@example.com",
            role = Role.STAFF,
            organization = "Old Org",
            department = "Old Dept",
            storageQuota = 1000L,
            notes = "Old notes"
        )
        val updateDTO = UpdateUserDTO(
            fullName = "Updated Name",
            email = "updated@example.com",
            organization = "New Org",
            role = Role.ADMIN,
            department = "New Dept",
            storageQuota = 2000L,
            notes = "New notes"
        )

        // When
        val updatedUser = updateDTO.applyTo(user)

        // Then
        assertEquals("Updated Name", updatedUser.fullName)
        assertEquals("updated@example.com", updatedUser.email)
        assertEquals("New Org", updatedUser.organization)
        assertEquals(Role.ADMIN, updatedUser.role)
        assertEquals("New Dept", updatedUser.department)
        assertEquals(2000L, updatedUser.storageQuota)
        assertEquals("New notes", updatedUser.notes)
        assertNotNull(updatedUser.updatedAt)
    }

    @Test
    fun `UpdateUserDTO applyTo should only update non-null fields`() {
        // Given
        val user = User(
            id = UUID.randomUUID(),
            fullName = "Original Name",
            email = "original@example.com",
            role = Role.STAFF,
            organization = "Old Org",
            department = "Old Dept",
            storageQuota = 1000L,
            notes = "Old notes"
        )
        val updateDTO = UpdateUserDTO(
            fullName = "Updated Name",
            notes = "Updated notes"
        )

        // When
        val updatedUser = updateDTO.applyTo(user)

        // Then
        assertEquals("Updated Name", updatedUser.fullName)
        assertEquals("original@example.com", updatedUser.email) // Should remain unchanged
        assertEquals(Role.STAFF, updatedUser.role) // Should remain unchanged
        assertEquals("Old Org", updatedUser.organization) // Should remain unchanged
        assertEquals("Old Dept", updatedUser.department) // Should remain unchanged
        assertEquals(1000L, updatedUser.storageQuota) // Should remain unchanged
        assertEquals("Updated notes", updatedUser.notes)
        assertNotNull(updatedUser.updatedAt)
    }

    @Test
    fun `UpdateUserDTO applyTo with empty DTO should only update timestamp`() {
        // Given
        val originalUpdatedAt = Instant.now().minusSeconds(100)
        val user = User(
            id = UUID.randomUUID(),
            fullName = "Original Name",
            email = "original@example.com",
            role = Role.STAFF,
            organization = "Old Org"
        )
        val updateDTO = UpdateUserDTO()

        // When
        val updatedUser = updateDTO.applyTo(user)

        // Then
        assertEquals("Original Name", updatedUser.fullName)
        assertEquals("original@example.com", updatedUser.email)
        assertEquals(Role.STAFF, updatedUser.role)
        assertEquals("Old Org", updatedUser.organization)
        assertNotNull(updatedUser.updatedAt)
    }

    @Test
    fun `Role enum should have all expected values`() {
        // When & Then
        assertEquals(Role.ADMIN, Role.valueOf("ADMIN"))
        assertEquals(Role.MANAGER, Role.valueOf("MANAGER"))
        assertEquals(Role.STAFF, Role.valueOf("STAFF"))
    }
}
