package com.userdetailservice.models

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class UserModelUnitTest {
    @Test
    fun `User should be created with all fields`() {
        val id = UUID.randomUUID()
        val now = Instant.now()
        val user = User(
            id = id,
            fullName = "Test User",
            email = "test@example.com",
            role = Role.MANAGER,
            organization = "Test Org",
            department = "IT",
            storageQuota = 1000000L,
            notes = "Test notes",
            createdAt = now,
            updatedAt = now,
            deleted = true
        )
        assertEquals(id, user.id)
        assertEquals("Test User", user.fullName)
        assertEquals("test@example.com", user.email)
        assertEquals(Role.MANAGER, user.role)
        assertEquals("Test Org", user.organization)
        assertEquals("IT", user.department)
        assertEquals(1000000L, user.storageQuota)
        assertEquals("Test notes", user.notes)
        assertEquals(now, user.createdAt)
        assertEquals(now, user.updatedAt)
        assertTrue(user.deleted)
    }

    @Test
    fun `User should be created with minimal fields`() {
        val user = User(
            fullName = "Minimal",
            email = "min@example.com",
            role = Role.STAFF
        )
        assertNull(user.id)
        assertEquals("Minimal", user.fullName)
        assertEquals("min@example.com", user.email)
        assertEquals(Role.STAFF, user.role)
        assertEquals("", user.username)
        assertEquals("", user.organization)
        assertNull(user.department)
        assertNull(user.storageQuota)
        assertNull(user.notes)
        assertFalse(user.deleted)
    }

    @Test
    fun `User fields should be mutable`() {
        val user = User(
            fullName = "Old Name",
            email = "old@example.com",
            role = Role.ADMIN
        )
        user.fullName = "New Name"
        user.email = "new@example.com"
        user.role = Role.MANAGER
        user.organization = "New Org"
        user.department = "New Dept"
        user.storageQuota = 12345L
        user.notes = "Updated notes"
        user.updatedAt = Instant.now()
        user.deleted = true

        assertEquals("New Name", user.fullName)
        assertEquals("new@example.com", user.email)
        assertEquals(Role.MANAGER, user.role)
        assertEquals("New Org", user.organization)
        assertEquals("New Dept", user.department)
        assertEquals(12345L, user.storageQuota)
        assertEquals("Updated notes", user.notes)
        assertTrue(user.deleted)
        assertNotNull(user.updatedAt)
    }

    @Test
    fun `Role enum should have all values`() {
        assertEquals(Role.ADMIN, Role.valueOf("ADMIN"))
        assertEquals(Role.MANAGER, Role.valueOf("MANAGER"))
        assertEquals(Role.STAFF, Role.valueOf("STAFF"))
    }
}
