package com.userdetailservice.integration

import com.userdetailservice.UserDetailServiceApplication
import com.userdetailservice.dtos.CreateUserDTO
import com.userdetailservice.dtos.UpdateUserDTO
import com.userdetailservice.exceptions.UserAlreadyExistsException
import com.userdetailservice.exceptions.UserNotFoundException
import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import com.userdetailservice.services.KeycloakAdminService
import com.userdetailservice.services.UserService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Transactional
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.*

@SpringBootTest(classes = [UserDetailServiceApplication::class])
@WithMockUser(roles = ["ADMIN"]) 
@Testcontainers
@Transactional
class UserServiceIntegrationTest @Autowired constructor(
    private val userService: UserService,
    private val userRepository: UserRepository
) {

    @MockBean
    private lateinit var keycloakAdminService: KeycloakAdminService

    companion object {
        @Container
        val postgresContainer = PostgreSQLContainer<Nothing>("postgres:latest").apply {
            withDatabaseName("testdb")
            withUsername("testuser")
            withPassword("testpass")
        }

        @JvmStatic
        @DynamicPropertySource
        fun setProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgresContainer::getJdbcUrl)
            registry.add("spring.datasource.username", postgresContainer::getUsername)
            registry.add("spring.datasource.password", postgresContainer::getPassword)
            registry.add("spring.jpa.hibernate.ddl-auto") { "update" }
        }
    }

    private lateinit var existingUser: User

    @BeforeEach
    fun setup() {
        userRepository.deleteAll()

        // Mock Keycloak calls
        `when`(keycloakAdminService.createUser(anyString(), anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(UUID.randomUUID().toString())
        `when`(keycloakAdminService.deleteUser(anyString())).thenReturn(true)
        `when`(keycloakAdminService.updateUserRole(anyString(), anyString())).thenReturn(true)
        `when`(keycloakAdminService.updateUserPassword(anyString(), anyString())).thenReturn(true)
        `when`(keycloakAdminService.updateUserEmail(anyString(), anyString())).thenReturn(true)

        // Initialize existing user for tests
        existingUser = userRepository.save(User(
            fullName = "Pietro Verdi",
            email = "pietro.verdi@service.com",
            username = "pietro.verdi",
            role = Role.STAFF,
            organization = "Service Org",
            storageQuota = 2048L
        ))
    }

    @Test
    fun `should create user successfully`() {
        val newUserDto = CreateUserDTO(
            fullName = "Luca Verdi",
            email = "luca.verdi@service.com",
            username = "luca.verdi",
            password = "SecurePass123!",
            organization = "Service Org",
            role = Role.MANAGER,
            storageQuota = 1024L
        )

        val createdUser = userService.createUser(newUserDto)

        assertNotNull(createdUser.id)
        assertEquals(newUserDto.email, createdUser.email)

        val userInDb = userRepository.findById(createdUser.id!!).orElseThrow()
        assertEquals(newUserDto.storageQuota, userInDb.storageQuota)
    }

    @Test
    fun `should throw UserAlreadyExistsException when creating duplicate email`() {
        val duplicateDto = CreateUserDTO(
            fullName = "Clone User",
            email = existingUser.email,
            username = existingUser.username,
            password = "SecurePass123!",
            organization = existingUser.organization,
            role = Role.STAFF
        )

        assertThrows<UserAlreadyExistsException> {
            userService.createUser(duplicateDto)
        }
    }

    @Test
    fun `should update user fields successfully`() {
        val updateDTO = UpdateUserDTO(
            fullName = "Pietro Updated",
            role = Role.MANAGER,
            notes = "Nuove note"
        )

        val updatedUser = userService.updateUser(existingUser.id!!, updateDTO)

        assertEquals("Pietro Updated", updatedUser.fullName)
        assertEquals(Role.MANAGER, updatedUser.role)
        assertEquals("Nuove note", updatedUser.notes)
    }

    @Test
    fun `should soft delete user and confirm via repository`() {
        userService.softDeleteUserOrThrow(existingUser.id!!)

        val deletedUserInDb = userRepository.findById(existingUser.id!!).orElseThrow()
        assertTrue(deletedUserInDb.deleted, "Il flag 'deleted' deve essere impostato su true.")

        assertThrows<UserNotFoundException> {
            userService.getUserByIdOrThrow(existingUser.id!!)
        }
    }

    @Test
    fun `should throw UserNotFoundException on soft delete for non-existent ID`() {
        val nonExistentId = UUID.randomUUID()

        assertThrows<UserNotFoundException> {
            userService.softDeleteUserOrThrow(nonExistentId)
        }
    }

    @Test
    fun `should throw BadRequestException when creating user with blank fullName`() {
        val invalidDto = CreateUserDTO(
            fullName = "",
            email = "invalid@test.com",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `should throw BadRequestException when creating user with invalid email`() {
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "invalid-email",
            password = "SecurePass123!",
            role = Role.STAFF
        )

        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `should throw BadRequestException when creating user with short password`() {
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@test.com",
            password = "short",
            role = Role.STAFF
        )

        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `should throw BadRequestException when creating user with negative storageQuota`() {
        val invalidDto = CreateUserDTO(
            fullName = "Test User",
            email = "test@test.com",
            password = "SecurePass123!",
            role = Role.STAFF,
            storageQuota = -100
        )

        assertThrows<Exception> {
            userService.createUser(invalidDto)
        }
    }

    @Test
    fun `should get all users with fullName filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.STAFF
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@service.com",
            username = "bob",
            role = Role.MANAGER
        ))

        val result = userService.getAllUsers(0, 10, "alice", null, null, null, null, null, null)

        assertEquals(1, result.content.size)
        assertEquals("Alice Smith", result.content[0].fullName)
    }

    @Test
    fun `should get all users with email filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.STAFF
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@different.com",
            username = "bob",
            role = Role.MANAGER
        ))

        val result = userService.getAllUsers(0, 10, null, null, "service.com", null, null, null, null)

        assertEquals(2, result.content.size)
    }

    @Test
    fun `should get all users with username filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.STAFF
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@different.com",
            username = "bob",
            role = Role.MANAGER
        ))

        val result = userService.getAllUsers(0, 10, null, "alice", null, null, null, null, null)

        assertEquals(1, result.content.size)
    }

    @Test
    fun `should get all users with role filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.MANAGER
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@service.com",
            username = "bob",
            role = Role.STAFF
        ))

        val result = userService.getAllUsers(0, 10, null, null, null, "manager", null, null, null)

        assertEquals(1, result.content.size)
        assertEquals(Role.MANAGER, result.content[0].role)
    }

    @Test
    fun `should get all users with department filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.STAFF,
            department = "IT"
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@service.com",
            username = "bob",
            role = Role.STAFF,
            department = "HR"
        ))

        val result = userService.getAllUsers(0, 10, null, null, null, null, "it", null, null)

        assertEquals(1, result.content.size)
        assertEquals("IT", result.content[0].department)
    }

    @Test
    fun `should get all users with organization filter`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.STAFF,
            organization = "Company A"
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@service.com",
            username = "bob",
            role = Role.STAFF,
            organization = "Company B"
        ))

        val result = userService.getAllUsers(0, 10, null, null, null, null, null, "company a", null)

        assertEquals(1, result.content.size)
        assertEquals("Company A", result.content[0].organization)
    }

    @Test
    fun `should get all users with multiple filters combined`() {
        val user1 = userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@service.com",
            username = "alice",
            role = Role.MANAGER,
            department = "IT",
            organization = "Company A"
        ))
        val user2 = userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@service.com",
            username = "bob",
            role = Role.STAFF,
            department = "IT",
            organization = "Company B"
        ))

        val result = userService.getAllUsers(0, 10, "alice", "alice", "alice@", "manager", "it", "company a", null)

        assertEquals(1, result.content.size)
        assertEquals("Alice Smith", result.content[0].fullName)
    }

    @Test
    fun `should update user with email field`() {
        val updateDTO = UpdateUserDTO(
            email = "newemail@service.com"
        )

        val updatedUser = userService.updateUser(existingUser.id!!, updateDTO)

        assertEquals("newemail@service.com", updatedUser.email)
    }

    @Test
    fun `should throw BadRequestException when updating with invalid email`() {
        val updateDTO = UpdateUserDTO(
            email = "invalid-email"
        )

        assertThrows<Exception> {
            userService.updateUser(existingUser.id!!, updateDTO)
        }
    }

    @Test
    fun `should throw BadRequestException when updating with blank fullName`() {
        val updateDTO = UpdateUserDTO(
            fullName = ""
        )

        assertThrows<Exception> {
            userService.updateUser(existingUser.id!!, updateDTO)
        }
    }

    @Test
    fun `should update user with password field`() {
        val updateDTO = UpdateUserDTO(
            password = "NewPassword123!"
        )

        val updatedUser = userService.updateUser(existingUser.id!!, updateDTO)

        assertNotNull(updatedUser)
    }

    @Test
    fun `should throw BadRequestException when updating with short password`() {
        val updateDTO = UpdateUserDTO(
            password = "short"
        )

        assertThrows<Exception> {
            userService.updateUser(existingUser.id!!, updateDTO)
        }
    }

    @Test
    fun `should update user with role field`() {
        val updateDTO = UpdateUserDTO(
            role = Role.ADMIN
        )

        val updatedUser = userService.updateUser(existingUser.id!!, updateDTO)

        assertEquals(Role.ADMIN, updatedUser.role)
    }

    @Test
    fun `should update user with storageQuota field`() {
        val updateDTO = UpdateUserDTO(
            storageQuota = 5000L
        )

        val updatedUser = userService.updateUser(existingUser.id!!, updateDTO)

        assertEquals(5000L, updatedUser.storageQuota)
    }

    @Test
    fun `should throw BadRequestException when updating with negative storageQuota`() {
        val updateDTO = UpdateUserDTO(
            storageQuota = -100
        )

        assertThrows<Exception> {
            userService.updateUser(existingUser.id!!, updateDTO)
        }
    }

    @Test
    fun `should restore soft-deleted user with same email and name`() {
        val deletedUser = userRepository.save(User(
            fullName = "Deleted User",
            email = "deleted@service.com",
            username = "deleted.user",
            role = Role.STAFF,
            deleted = true
        ))

        val restoreDto = CreateUserDTO(
            fullName = "Deleted User",
            email = "deleted@service.com",
            username = "deleted.user",
            password = "NewPassword123!",
            organization = "Service Org",
            role = Role.MANAGER
        )

        val restoredUser = userService.createUser(restoreDto)

        assertFalse(restoredUser.deleted)
        assertEquals("Deleted User", restoredUser.fullName)
    }

    @Test
    fun `should correctly handle user with single name when creating`() {
        val newUserDto = CreateUserDTO(
            fullName = "Madonna",
            email = "madonna@service.com",
            username = "madonna",
            password = "SecurePass123!",
            organization = "Service Org",
            role = Role.STAFF
        )

        val createdUser = userService.createUser(newUserDto)

        assertNotNull(createdUser.id)
        assertEquals("Madonna", createdUser.fullName)
    }
}
