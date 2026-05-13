package com.userdetailservice.repositories

import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.domain.PageRequest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.UUID

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryIntegrationTest @Autowired constructor(
    private val userRepository: UserRepository
) {

    companion object {
        @Container
        val postgresContainer =
            PostgreSQLContainer<Nothing>("postgres:latest").apply {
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

    private lateinit var user1: User
    private lateinit var user2: User

    @BeforeEach
    fun setUp() {
        userRepository.deleteAll()

        user1 = User(
            fullName = "Mario Rossi",
            email = "mario.rossi@test.com",
            username = "mario.rossi",
            role = Role.ADMIN,
            deleted = false
        )
        user2 = User(
            fullName = "Laura Bianchi",
            email = "laura.bianchi@test.com",
            username = "laura.bianchi",
            role = Role.STAFF,
            deleted = true
        )

        userRepository.saveAll(listOf(user1, user2))
    }

    @Test
    fun `should create and find a user`() {
        val newUser = User(
            fullName = "Giovanni Verdi",
            email = "giovanni.verdi@test.com",
            username = "giovanni.verdi",
            role = Role.MANAGER,
            organization = "Acme Corp"
        )

        val savedUser = userRepository.save(newUser)
        val foundUser = userRepository.findById(savedUser.id!!).orElse(null)

        assertNotNull(foundUser)
        assertEquals(newUser.email, foundUser!!.email)
    }

    @Test
    fun `should only find non-deleted users using findAllByDeletedFalse`() {
        val page = userRepository.findAllByDeletedFalse(PageRequest.of(0, 10))

        assertEquals(1, page.totalElements)
        assertEquals(user1.id, page.content[0].id)
    }

    @Test
    fun `should find user by full name or email (non-deleted only)`() {
        var foundUsers = userRepository.findByFullNameOrEmail(user1.fullName, "nonexistent@test.com")
        assertEquals(1, foundUsers.size)
        assertEquals(user1.id, foundUsers[0].id)

        // Should find user2 even though it's soft-deleted (needed for restore logic)
        foundUsers = userRepository.findByFullNameOrEmail(user2.fullName, user2.email)
        assertEquals(1, foundUsers.size)
        assertEquals(user2.id, foundUsers[0].id)
        assertTrue(foundUsers[0].deleted)
    }

    @Test
    fun `should page through non-deleted users correctly`() {
        val numUsersToCreate = 10
        val newUsers = (1..numUsersToCreate).map { i ->
            User(
                fullName = "Test User $i",
                email = "test$i@page.com",
                username = "test$i",
                role = Role.STAFF,
                deleted = false
            )
        }
        userRepository.saveAll(newUsers)

        val page1 = userRepository.findAllByDeletedFalse(PageRequest.of(0, 5))

        assertEquals(11, page1.totalElements, "Dovrebbe trovare 11 utenti non cancellati totali.")
        assertEquals(5, page1.content.size, "La prima pagina dovrebbe avere 5 elementi.")
        assertEquals(3, page1.totalPages, "Ci aspettiamo 3 pagine (5 + 5 + 1).")

        val page3 = userRepository.findAllByDeletedFalse(PageRequest.of(2, 5))

        assertEquals(1, page3.content.size, "L'ultima pagina dovrebbe contenere l'elemento rimanente.")

        val totalFound = page1.content.plus(userRepository.findAllByDeletedFalse(PageRequest.of(1, 5)).content)
            .plus(page3.content)

        val deletedUserFound = totalFound.any { it.email == user2.email }
        assertFalse(deletedUserFound, "L'utente soft-deleted (user2) non deve apparire in nessuna pagina.")
    }
}
