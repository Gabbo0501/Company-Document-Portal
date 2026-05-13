package com.userdetailservice.e2e

import com.userdetailservice.config.TestJwtConfig
import com.userdetailservice.dtos.CreateUserDTO
import com.userdetailservice.dtos.UserDTO
import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import com.userdetailservice.services.KeycloakAdminService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtConfig::class)
@Testcontainers
class UserE2eTest(@Autowired private val test: TestRestTemplate, @Autowired private val userRepository: UserRepository) {

    @MockitoBean
    private lateinit var keycloakAdminService: KeycloakAdminService

    companion object {
        @Container
        val postgreSQLContainer = PostgreSQLContainer<Nothing>("postgres:latest").apply {
            withDatabaseName("e2e_test")
            withUsername("e2e")
            withPassword("e2e")
        }

        @DynamicPropertySource
        @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgreSQLContainer::getJdbcUrl)
            registry.add("spring.datasource.username", postgreSQLContainer::getUsername)
            registry.add("spring.datasource.password", postgreSQLContainer::getPassword)
        }
    }

    @BeforeEach
    fun authInterceptor() {
        // Add Bearer token to every request; TestJwtConfig will accept it
        test.restTemplate.interceptors.add { request, body, execution ->
            request.headers.setBearerAuth("test-token")
            execution.execute(request, body)
        }

        userRepository.deleteAll()

        // Mock Keycloak admin functions
        `when`(keycloakAdminService.createUser(anyString(), anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(UUID.randomUUID().toString())
        `when`(keycloakAdminService.updateUserRole(anyString(), anyString())).thenReturn(true)
        `when`(keycloakAdminService.updateUserPassword(anyString(), anyString())).thenReturn(true)
        `when`(keycloakAdminService.updateUserEmail(anyString(), anyString())).thenReturn(true)
        `when`(keycloakAdminService.deleteUser(anyString())).thenReturn(true)
    }

    //GET /api/users: 200
    @Test
    fun getAllUsers(){
        val response = test.exchange("/api/users", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    //GET /api/users/{id}: 200
    @Test
    fun getSingleUser(){
        val user = userRepository.save(User(fullName = "Test user", email = "ab@caa.com", username = "ab", role = Role.ADMIN))

        val response = test.exchange("/api/users/${user.id}", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    //GET /api/users/{id}: 404
    @Test
    fun getUserNotFound(){
        val user = userRepository.save(User(fullName = "Test user", email = "aa@caa.com", username = "aa", role = Role.ADMIN))

        val response = test.exchange("/api/users/${UUID.randomUUID()}", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //POST /api/users: 201
    @Test
    fun createUser(){
        val newUser = CreateUserDTO(
            fullName = "New User Test",
            email = "newuser@test.com",
            username = "newuser",
            password = "SecurePass123!",
            role = Role.STAFF,
            organization = "Test Org",
            department = "IT"
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body)
        assertEquals("New User Test", response.body!!["fullName"])
        assertEquals("newuser@test.com", response.body!!["email"])
        assertEquals("STAFF", response.body!!["role"])
        
        // Verify in database
        val savedUser = userRepository.findByFullNameOrEmail("New User Test", "newuser@test.com")
        assertEquals(1, savedUser.size)
        assertEquals("New User Test", savedUser[0].fullName)
    }

    //POST /api/users: 409 (conflict when user already exists)
    @Test
    fun createUserConflict(){
        val newUser = CreateUserDTO(
            fullName = "Conflict User",
            email = "conflict@test.com",
            username = "conflict",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER
        )
        val request = HttpEntity(newUser)

        // First creation should succeed
        val response1 = test.postForEntity("/api/users", request, Map::class.java)
        assertEquals(HttpStatus.CREATED, response1.statusCode)

        // Second creation with same email should fail with 409 Conflict
        val response2 = test.postForEntity("/api/users", request, Void::class.java)
        assertEquals(HttpStatus.CONFLICT, response2.statusCode)
    }

    //PATCH /api/users/{id}: 200
    @Test
    fun patchUser(){
        val user = userRepository.save(User(fullName = "Test Patch", email = "ba@cd.com", username = "ba", role = Role.STAFF))

        val body = mapOf("fullName" to "Test update")
        val headers = HttpHeaders()
        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, UserDTO::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(body.values.toString(), "[${response.body?.fullName}]")
    }

    //PATCH /api/users/{id}: 404
    @Test
    fun patchUserNotFound(){
        val user = userRepository.save(User(fullName = "Test Patch", email = "ba@ad.com", username = "ba2", role = Role.STAFF))

        val body = mapOf("fullName" to "Test update")
        val headers = HttpHeaders()
        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/users/${UUID.randomUUID()}", HttpMethod.PATCH, request, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //DELETE /api/users/{id}: 204
    @Test
    fun deleteUser(){
        val user = userRepository.save(User(fullName = "Test Delete", email = "ab@cd.com", username = "ab2", role = Role.STAFF))

        val response = test.exchange("/api/users/${user.id}", HttpMethod.DELETE, null, Void::class.java)

        val deleted = userRepository.findById(user.id!!).get()
        assertEquals(HttpStatus.NO_CONTENT, response.statusCode)
        assertTrue(deleted.deleted)
    }

    //DELETE /api/users/{id}: 404
    @Test
    fun deleteUserNotFound(){
        val user = userRepository.save(User(fullName = "Test Delete NotFound", email = "cb@cd.com", username = "cb", role = Role.STAFF))

        val response = test.exchange("/api/users/${UUID.randomUUID()}", HttpMethod.DELETE, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    // Test GET /api/users with filters
    @Test
    fun getAllUsersWithFullNameFilter(){
        userRepository.save(User(fullName = "Alice Smith", email = "alice@test.com", username = "alice", role = Role.STAFF))
        userRepository.save(User(fullName = "Bob Johnson", email = "bob@test.com", username = "bob", role = Role.MANAGER))

        val response = test.exchange("/api/users?fullName=alice", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithEmailFilter(){
        userRepository.save(User(fullName = "Alice Smith", email = "alice@test.com", username = "alice", role = Role.STAFF))
        userRepository.save(User(fullName = "Bob Johnson", email = "bob@different.com", username = "bob", role = Role.MANAGER))

        val response = test.exchange("/api/users?email=test.com", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithRoleFilter(){
        userRepository.save(User(fullName = "Alice Smith", email = "alice@test.com", username = "alice", role = Role.MANAGER))
        userRepository.save(User(fullName = "Bob Johnson", email = "bob@test.com", username = "bob", role = Role.STAFF))

        val response = test.exchange("/api/users?role=manager", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithDepartmentFilter(){
        userRepository.save(User(fullName = "Alice Smith", email = "alice@test.com", username = "alice", role = Role.STAFF, department = "IT"))
        userRepository.save(User(fullName = "Bob Johnson", email = "bob@test.com", username = "bob", role = Role.STAFF, department = "HR"))

        val response = test.exchange("/api/users?department=it", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithOrganizationFilter(){
        userRepository.save(User(fullName = "Alice Smith", email = "alice@test.com", username = "alice", role = Role.STAFF, organization = "Company A"))
        userRepository.save(User(fullName = "Bob Johnson", email = "bob@test.com", username = "bob", role = Role.STAFF, organization = "Company B"))

        val response = test.exchange("/api/users?organization=company%20a", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithSortDesc(){
        val response = test.exchange("/api/users?sort=fullName-DESC", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun getAllUsersWithMultipleFilters(){
        userRepository.save(User(
            fullName = "Alice Smith",
            email = "alice@test.com",
            username = "alice",
            role = Role.MANAGER,
            department = "IT",
            organization = "Company A"
        ))
        userRepository.save(User(
            fullName = "Bob Johnson",
            email = "bob@test.com",
            username = "bob",
            role = Role.STAFF,
            department = "IT",
            organization = "Company B"
        ))

        val response = test.exchange("/api/users?fullName=alice&email=alice&role=manager&department=it&organization=company", HttpMethod.GET, null, Map::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun createUserWithInvalidEmail(){
        val newUser = CreateUserDTO(
            fullName = "Invalid Email User",
            email = "invalid-email",
            password = "SecurePass123!",
            role = Role.STAFF
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun createUserWithShortPassword(){
        val newUser = CreateUserDTO(
            fullName = "Short Password User",
            email = "short@test.com",
            password = "short",
            role = Role.STAFF
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun createUserWithBlankFullName(){
        val newUser = CreateUserDTO(
            fullName = "",
            email = "blank@test.com",
            password = "SecurePass123!",
            role = Role.STAFF
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun createUserWithNegativeStorageQuota(){
        val newUser = CreateUserDTO(
            fullName = "Negative Quota User",
            email = "negative@test.com",
            password = "SecurePass123!",
            role = Role.STAFF,
            storageQuota = -100
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun updateUserWithInvalidEmail(){
        val user = userRepository.save(User(fullName = "Update Test", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("email" to "invalid-email")
        val headers = HttpHeaders()
        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun updateUserWithShortPassword(){
        val user = userRepository.save(User(fullName = "Update Test", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("password" to "short")
        val headers = HttpHeaders()
        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun updateUserWithNegativeStorageQuota(){
        val user = userRepository.save(User(fullName = "Update Test", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("storageQuota" to -100)
        val headers = HttpHeaders()
        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    @Test
    fun updateUserWithNewRole(){
        val user = userRepository.save(User(fullName = "Update Role", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("role" to Role.MANAGER)
        val request = HttpEntity(body)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, UserDTO::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(Role.MANAGER, response.body?.role)
    }

    @Test
    fun updateUserWithNewPassword(){
        val user = userRepository.save(User(fullName = "Update Password", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("password" to "NewPassword123!")
        val request = HttpEntity(body)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, UserDTO::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun restoreSoftDeletedUser(){
        val deletedUser = userRepository.save(User(
            fullName = "Deleted User",
            email = "deleted@test.com",
            username = "deleted",
            role = Role.STAFF,
            deleted = true
        ))

        val newUser = CreateUserDTO(
            fullName = "Deleted User",
            email = "deleted@test.com",
            username = "deleted",
            password = "SecurePass123!",
            organization = "Test Org",
            role = Role.MANAGER
        )
        val request = HttpEntity(newUser)

        val response = test.postForEntity("/api/users", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
    }

    @Test
    fun updateUserWithBlankFullName(){
        val user = userRepository.save(User(fullName = "Update Test", email = "update@test.com", username = "update", role = Role.STAFF))

        val body = mapOf("fullName" to "")
        val request = HttpEntity(body)

        val response = test.exchange("/api/users/${user.id}", HttpMethod.PATCH, request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }
}
