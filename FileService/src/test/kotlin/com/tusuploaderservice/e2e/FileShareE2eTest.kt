package com.tusuploaderservice.e2e

import com.tusuploaderservice.config.TestJwtConfig
import com.tusuploaderservice.dtos.FileDTO
import com.tusuploaderservice.dtos.FileShareDTO
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.services.UserDetailServiceClient
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.util.UriComponentsBuilder
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtConfig::class)
@Testcontainers
class FileShareE2eTest(
    @Autowired private val test: TestRestTemplate,
    @Autowired private val fileRepository: FileRepository,
    @Autowired private val fileShareRepository: FileShareRepository,
    @Autowired private val userDetailServiceClient: UserDetailServiceClient
) {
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
    fun setup() {
        // Ensure every request carries a Bearer token recognized by TestJwtConfig
        test.restTemplate.interceptors.clear()
        test.restTemplate.interceptors.add { request, body, execution ->
            request.headers.setBearerAuth("test-token")
            execution.execute(request, body)
        }

        // Clean up before each test
        fileShareRepository.deleteAll()
        fileRepository.deleteAll()

        // Create files with the TEST_USER_ID as owner so access checks pass
        fileRepository.saveAll(
            listOf(
                File(
                    ownerId = TestJwtConfig.TEST_USER_ID,
                    latestFilename = "test1.txt",
                    latestSize = 100,
                    latestContentType = "application/octet-stream",
                    createdAt = Instant.now().minusSeconds(3600)
                ),
                File(
                    ownerId = TestJwtConfig.TEST_USER_ID,
                    latestFilename = "image.png",
                    latestSize = 5000,
                    latestContentType = "application/octet-stream",
                    createdAt = Instant.now()
                )
            )
        )
    }

    //GET /api/files/{id}/shares: 200
    @Test
    fun getSharedFile(){
        val file = fileRepository.findAll().toList()[0]
        val fs = fileShareRepository.save(FileShare(
            file= file
        ))

        val response = test.exchange("/api/files/${file.id}/shares", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    //GET /api/files/{id}/shares: 404
    @Test
    fun getSharedFileNotFound(){
        val file = fileRepository.findAll().toList()[0]


        val response = test.exchange("/api/files/${UUID.randomUUID()}/shares", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }
    
    //DELETE /api/files/{id}/shares/{shareId}: 204
    @Test
    fun deleteFileShare(){
        val file = fileRepository.findAll().toList()[0]
        val userId = UUID.randomUUID().toString()
        val fs = fileShareRepository.save(FileShare(
            file= file,
            sharedWith = userId
        ))

        val response = test.exchange("/api/files/${file.id}/shares/${fs.id}", HttpMethod.DELETE, null, Void::class.java)

        assertEquals(HttpStatus.NO_CONTENT, response.statusCode)
    }

    //DELETE /api/files/{id}/shares/{shareId}: 404
    @Test
    fun deleteFileNotFound(){
        val file = fileRepository.findAll().toList()[0]
        val userId = UUID.randomUUID().toString()
        val fs = fileShareRepository.save(FileShare(
            file= file,
            sharedWith = userId
        ))

        val response = test.exchange("/api/files/${UUID.randomUUID()}/shares/${fs.id}", HttpMethod.DELETE, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //DELETE /api/files/{id}/shares/{shareId}: 404
    @Test
    fun deleteShareNotFound(){
        val file = fileRepository.findAll().toList()[0]
        val userId = UUID.randomUUID().toString()
        val fs = fileShareRepository.save(FileShare(
            file= file,
            sharedWith = userId
        ))

        val response = test.exchange("/api/files/${file.id}/shares/${UUID.randomUUID()}", HttpMethod.DELETE, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //POST /api/files/{id}/shares: 404
    @Test
    fun postFIleNotFound(){
        val file = fileRepository.findAll().toList()[0]
        val userId = UUID.randomUUID().toString()

        val uri = UriComponentsBuilder
            .fromUriString("/api/files/${UUID.randomUUID()}/shares")
            .queryParam("userId", userId)
            .queryParam("permission", "READ")
            .build()
            .toUri()

        val response = test.exchange(uri, HttpMethod.POST, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }
    
    //POST /api/files/{id}/shares: 404
    @Test
    fun postUserNotFound(){
        val file = fileRepository.findAll().toList()[0]

        val uri = UriComponentsBuilder
            .fromUriString("/api/files/${file.id}/shares")
            .queryParam("userId", UUID.randomUUID())
            .queryParam("permission", "READ")
            .build()
            .toUri()

        val response = test.exchange(uri, HttpMethod.POST, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }
}