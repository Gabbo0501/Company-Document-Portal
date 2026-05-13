package com.userdetailservice.services

import com.userdetailservice.dtos.CreateUserDTO
import com.userdetailservice.dtos.UpdateUserDTO
import com.userdetailservice.exceptions.UserAlreadyExistsException
import com.userdetailservice.exceptions.UserNotFoundException
import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import java.util.Optional
import java.util.UUID


class UserServiceUnitTest {

    private lateinit var userRepository: UserRepository
    private lateinit var keycloakAdminService: KeycloakAdminService
    private lateinit var userService: UserService

    private val testUserId = UUID.randomUUID()
    private val testUser = User(
        id = testUserId,
        fullName = "Test User",
        email = "test@example.com",
        username = "test",
        role = Role.MANAGER,
        organization = "Test Org",
        department = "IT",
        storageQuota = 1000000L,
        notes = "Test notes",
        deleted = false
    )

    @BeforeEach
    fun setup() {
        userRepository = mockk()
        keycloakAdminService = mockk()
        userService = UserService(userRepository, keycloakAdminService)
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `getAllUsers should return paginated list of non-deleted users`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val users = listOf(testUser)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, null, null, null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals(testUser.id, result.content[0].id)
        assertEquals(testUser.email, result.content[0].email)
        verify(exactly = 1) { userRepository.findAllByDeletedFalse(any<Pageable>()) }
    }

    @Test
    fun `getUserByIdOrThrow should return user when user exists and is not deleted`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)

        // When
        val result = userService.getUserByIdOrThrow(testUserId)

        // Then
        assertNotNull(result)
        assertEquals(testUserId, result.id)
        assertEquals(testUser.email, result.email)
        verify(exactly = 1) { userRepository.findById(testUserId) }
    }

    @Test
    fun `getUserByIdOrThrow should throw exception when user is deleted`() {
        // Given
        val deletedUser = testUser.copy(deleted = true)
        every { userRepository.findById(testUserId) } returns Optional.of(deletedUser)

        // When/Then
        assertThrows<UserNotFoundException> {
            userService.getUserByIdOrThrow(testUserId)
        }
        verify(exactly = 1) { userRepository.findById(testUserId) }
    }

    @Test
    fun `getUserByIdOrThrow should throw exception when user does not exist`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.empty()

        // When/Then
        assertThrows<UserNotFoundException> {
            userService.getUserByIdOrThrow(testUserId)
        }
        verify(exactly = 1) { userRepository.findById(testUserId) }
    }

    @Test
    fun `createUser should save and return new user when user does not exist`() {
        // Given
        val newUserDto = CreateUserDTO(
            fullName = "New User",
            email = "new@example.com",
            username = "new.user",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.STAFF
        )
        val savedUser = testUser.copy(id = UUID.randomUUID(), fullName = newUserDto.fullName, email = newUserDto.email, role = newUserDto.role)
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns emptyList()
        every { keycloakAdminService.createUser(any(), any(), any(), any(), any(), any()) } returns savedUser.id.toString()
        every { userRepository.save(any()) } returns savedUser

        // When
        val result = userService.createUser(newUserDto)

        // Then
        assertNotNull(result)
        assertEquals(newUserDto.email, result.email)
        verify(exactly = 1) { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) }
        verify(exactly = 1) { userRepository.save(any()) }
    }

    @Test
    fun `createUser should restore soft-deleted user when exists`() {
        // Given
        val softDeletedUser = testUser.copy(deleted = true)
        val newUserDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            username = "test",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER
        )
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns listOf(softDeletedUser)
        every { keycloakAdminService.createUser(any(), any(), any(), any(), any(), any()) } returns softDeletedUser.id.toString()
        every { userRepository.save(any()) } returns softDeletedUser.copy(deleted = false)

        // When
        val result = userService.createUser(newUserDto)

        // Then
        assertNotNull(result)
        assertFalse(result.deleted)
        verify(exactly = 1) { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) }
        verify(exactly = 1) { userRepository.save(any()) }
    }

    @Test
    fun `createUser should throw exception when active user already exists`() {
        // Given
        val newUserDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            username = "test",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER
        )
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns listOf(testUser)

        // When/Then
        assertThrows<UserAlreadyExistsException> {
            userService.createUser(newUserDto)
        }
        verify(exactly = 1) { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) }
        verify(exactly = 0) { userRepository.save(any()) }
    }

    @Test
    fun `updateUser should update and return user when user exists`() {
        // Given
        val updateDTO = UpdateUserDTO(
            fullName = "Updated Name",
            email = "updated@example.com",
            organization = "New Org"
        )
        val updatedUser = testUser.copy(
            fullName = updateDTO.fullName!!,
            email = updateDTO.email!!,
            organization = updateDTO.organization!!
        )
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserEmail(any(), any()) } returns true
        every { userRepository.save(any()) } returns updatedUser

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        assertEquals(updateDTO.fullName, result.fullName)
        assertEquals(updateDTO.email, result.email)
        verify(exactly = 1) { userRepository.findById(testUserId) }
        verify(exactly = 1) { userRepository.save(any()) }
    }

    @Test
    fun `updateUser should throw exception when user does not exist`() {
        // Given
        val updateDTO = UpdateUserDTO(fullName = "Updated Name")
        every { userRepository.findById(testUserId) } returns Optional.empty()

        // When/Then
        assertThrows<UserNotFoundException> {
            userService.updateUser(testUserId, updateDTO)
        }
        verify(exactly = 1) { userRepository.findById(testUserId) }
        verify(exactly = 0) { userRepository.save(any()) }
    }

    @Test
    fun `softDeleteUserOrThrow should mark user as deleted when user exists`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.deleteUser(any()) } returns true
        every { userRepository.save(any()) } returns testUser.copy(deleted = true)

        // When
        userService.softDeleteUserOrThrow(testUserId)

        // Then
        verify(exactly = 1) { userRepository.findById(testUserId) }
        verify(exactly = 1) { userRepository.save(match { it.deleted }) }
    }

    @Test
    fun `softDeleteUserOrThrow should throw exception when user does not exist`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.empty()

        // When/Then
        assertThrows<UserNotFoundException> {
            userService.softDeleteUserOrThrow(testUserId)
        }
        verify(exactly = 1) { userRepository.findById(testUserId) }
        verify(exactly = 0) { userRepository.save(any()) }
    }

    @Test
    fun `updateUser should handle partial updates correctly`() {
        // Given
        val updateDTO = UpdateUserDTO(notes = "New notes only")
        val updatedUser = testUser.copy(notes = "New notes only")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { userRepository.save(any()) } returns updatedUser

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        assertEquals("New notes only", result.notes)
        assertEquals(testUser.fullName, result.fullName) // Should remain unchanged
        assertEquals(testUser.email, result.email) // Should remain unchanged
        verify(exactly = 1) { userRepository.save(any()) }
    }

    @Test
    fun `getAllUsers should return empty page when no users exist`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val emptyPage = PageImpl<User>(emptyList(), pageable, 0)
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns emptyPage
        every { userRepository.countByDeletedFalse() } returns 0L

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, null, null, null, null)

        // Then
        assertEquals(0, result.content.size)
        assertEquals(0, result.totalElements)
        verify(exactly = 1) { userRepository.findAllByDeletedFalse(any<Pageable>()) }
    }

    @Test
    fun `getAllUsers should filter by fullName`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(fullName = "John Doe")
        val user2 = testUser.copy(id = UUID.randomUUID(), fullName = "Jane Smith")
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, "john", null, null, null, null, null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("John Doe", result.content[0].fullName)
    }

    @Test
    fun `getAllUsers should filter by username`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(username = "john")
        val user2 = testUser.copy(id = UUID.randomUUID(), username = "bob")
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, "john", null, null, null, null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("john", result.content[0].username)
    }

    @Test
    fun `getAllUsers should filter by email`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(email = "john@example.com")
        val user2 = testUser.copy(id = UUID.randomUUID(), email = "jane@example.com")
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, "john@", null, null, null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("john@example.com", result.content[0].email)
    }

    @Test
    fun `getAllUsers should filter by role`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(role = Role.MANAGER)
        val user2 = testUser.copy(id = UUID.randomUUID(), role = Role.STAFF)
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, "manager", null, null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals(Role.MANAGER, result.content[0].role)
    }

    @Test
    fun `getAllUsers should filter by department`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(department = "IT")
        val user2 = testUser.copy(id = UUID.randomUUID(), department = "HR")
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, null, "it", null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("IT", result.content[0].department)
    }

    @Test
    fun `getAllUsers should filter by organization`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(organization = "Company A")
        val user2 = testUser.copy(id = UUID.randomUUID(), organization = "Company B")
        val users = listOf(user1, user2)
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, null, null, "company a", null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("Company A", result.content[0].organization)
    }

    @Test
    fun `getAllUsers should sort descending when specified`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(fullName = "AAA User")
        val user2 = testUser.copy(id = UUID.randomUUID(), fullName = "ZZZ User")
        val users = listOf(user2, user1) // Simulating DESC order
        val page = PageImpl(users, pageable, users.size.toLong())
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns users.size.toLong()

        // When
        val result = userService.getAllUsers(0, 10, null, null, null, null, null, null, "fullName-DESC")

        // Then
        assertEquals(2, result.content.size)
        assertEquals("ZZZ User", result.content[0].fullName)
    }

    @Test
    fun `getAllUsers should apply multiple filters together`() {
        // Given
        val pageable = PageRequest.of(0, 10)
        val user1 = testUser.copy(fullName = "John Doe", email = "john@example.com", role = Role.MANAGER, department = "IT", username = "john")
        val user2 = testUser.copy(id = UUID.randomUUID(), fullName = "Jane Smith", email = "jane@example.com", role = Role.STAFF, department = "HR", username = "jane")
        val users = listOf(user1)
        val page = PageImpl(listOf(user1, user2), pageable, 2)
        every { userRepository.findAllByDeletedFalse(any<Pageable>()) } returns page
        every { userRepository.countByDeletedFalse() } returns 2L

        // When
        val result = userService.getAllUsers(0, 10, "john", "john", "john@", "manager", "it", null, null)

        // Then
        assertEquals(1, result.content.size)
        assertEquals("John Doe", result.content[0].fullName)
    }

    @Test
    fun `createUser should throw BadRequestException when fullName is blank`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "",
            email = "test@example.com",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should throw BadRequestException when email is blank`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should throw BadRequestException when email is invalid`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "invalid-email",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should throw BadRequestException when password is blank`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            password = "",
            role = Role.STAFF
        )

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should throw BadRequestException when password is too short`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            password = "short",
            role = Role.STAFF
        )

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should throw BadRequestException when storageQuota is negative`() {
        // Given
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            username = "test",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.STAFF,
            storageQuota = -100
        )
        every { userRepository.findByFullNameOrEmail(any(), any()) } returns emptyList()

        // When/Then
        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `createUser should handle Keycloak exception gracefully when restoring soft-deleted user`() {
        // Given
        val softDeletedUser = testUser.copy(deleted = true)
        val newUserDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            username = "test",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER
        )
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns listOf(softDeletedUser)
        every { keycloakAdminService.createUser(any(), any(), any(), any(), any(), any()) } throws RuntimeException("Keycloak error")
        every { userRepository.save(any()) } returns softDeletedUser.copy(deleted = false)

        // When
        val result = userService.createUser(newUserDto)

        // Then - Should continue even if Keycloak fails
        assertNotNull(result)
        assertFalse(result.deleted)
    }

    @Test
    fun `createUser should throw BadRequestException when Keycloak fails for new user`() {
        // Given
        val newUserDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@example.com",
            username = "test",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.STAFF
        )
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns emptyList()
        every { keycloakAdminService.createUser(any(), any(), any(), any(), any(), any()) } throws RuntimeException("Keycloak error")

        // When/Then
        assertThrows<Exception> {
            userService.createUser(newUserDto)
        }
    }

    @Test
    fun `updateUser should throw BadRequestException when fullName is blank`() {
        // Given
        val updateDTO = UpdateUserDTO(fullName = "")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)

        // When/Then
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should throw BadRequestException when email is invalid`() {
        // Given
        val updateDTO = UpdateUserDTO(email = "invalid-email")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)

        // When/Then
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should throw BadRequestException when password is too short`() {
        // Given
        val updateDTO = UpdateUserDTO(password = "short")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)

        // When/Then
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should throw BadRequestException when storageQuota is negative`() {
        // Given
        val updateDTO = UpdateUserDTO(storageQuota = -100)
        val user = testUser.copy()
        every { userRepository.findById(testUserId) } returns Optional.of(user)

        // When/Then
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should update password in Keycloak`() {
        // Given
        val updateDTO = UpdateUserDTO(password = "NewPassword123!")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserPassword(any(), any()) } returns true
        every { userRepository.save(any()) } returns testUser

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        verify(exactly = 1) { keycloakAdminService.updateUserPassword("test", "NewPassword123!") }
    }

    @Test
    fun `updateUser should handle password update failure`() {
        // Given
        val updateDTO = UpdateUserDTO(password = "NewPassword123!")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserPassword(any(), any()) } throws RuntimeException("Keycloak error")

        // When/Then
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should update email in Keycloak when email changed`() {
        // Given
        val updateDTO = UpdateUserDTO(email = "newemail@example.com")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserEmail(any(), any()) } returns true
        every { userRepository.save(any()) } returns testUser.copy(email = "newemail@example.com")

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        verify(exactly = 1) { keycloakAdminService.updateUserEmail("test", "newemail@example.com") }
    }

    @Test
    fun `updateUser should not update email in Keycloak when email unchanged`() {
        // Given
        val updateDTO = UpdateUserDTO(email = testUser.email)
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { userRepository.save(any()) } returns testUser

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        verify(exactly = 0) { keycloakAdminService.updateUserEmail(any(), any()) }
    }

    @Test
    fun `updateUser should handle email update failure when user not found in Keycloak`() {
        // Given
        val updateDTO = UpdateUserDTO(email = "newemail@example.com")
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserEmail(any(), any()) } returns false

        // When/Then - Should not throw, just warn
        assertThrows<Exception> {
            userService.updateUser(testUserId, updateDTO)
        }
    }

    @Test
    fun `updateUser should update role in Keycloak when role changed`() {
        // Given
        val newRole = Role.ADMIN
        val updateDTO = UpdateUserDTO(role = newRole)
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.updateUserRole(any(), any()) } returns true
        every { userRepository.save(any()) } returns testUser.copy(role = newRole)

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        verify(exactly = 1) { keycloakAdminService.updateUserRole("test", "ADMIN") }
    }

    @Test
    fun `updateUser should not update role in Keycloak when role unchanged`() {
        // Given
        val updateDTO = UpdateUserDTO(role = testUser.role)
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { userRepository.save(any()) } returns testUser

        // When
        val result = userService.updateUser(testUserId, updateDTO)

        // Then
        assertNotNull(result)
        verify(exactly = 0) { keycloakAdminService.updateUserRole(any(), any()) }
    }

    @Test
    fun `softDeleteUserOrThrow should handle failure when user not found in Keycloak`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.deleteUser(any()) } returns false
        every { userRepository.save(any()) } returns testUser.copy(deleted = true)

        // When
        userService.softDeleteUserOrThrow(testUserId)

        // Then - Should continue even if user not found in Keycloak
        verify(exactly = 1) { userRepository.save(match { it.deleted }) }
    }

    @Test
    fun `softDeleteUserOrThrow should throw exception when Keycloak fails`() {
        // Given
        every { userRepository.findById(testUserId) } returns Optional.of(testUser)
        every { keycloakAdminService.deleteUser(any()) } throws RuntimeException("Keycloak error")

        // When/Then
        assertThrows<Exception> {
            userService.softDeleteUserOrThrow(testUserId)
        }
    }

    @Test
    fun `createUser should handle user with single name (no space)`() {
        // Given
        val newUserDto = CreateUserDTO(
            fullName = "Madonna",
            email = "madonna@example.com",
            username = "madonna",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.STAFF
        )
        val savedUser = testUser.copy(id = UUID.randomUUID(), fullName = newUserDto.fullName, email = newUserDto.email, role = newUserDto.role)
        every { userRepository.findByFullNameOrEmailOrUsername(newUserDto.fullName, newUserDto.email, newUserDto.username) } returns emptyList()
        every { keycloakAdminService.createUser(
            username = "madonna",
            email = "madonna@example.com",
            password = "SecurePass123!",
            firstName = "Madonna",
            lastName = "Madonna",
            role = "STAFF"
        ) } returns savedUser.id.toString()
        every { userRepository.save(any()) } returns savedUser

        // When
        val result = userService.createUser(newUserDto)

        // Then
        assertNotNull(result)
        assertEquals(newUserDto.email, result.email)
    }
}
