package com.tusuploaderservice.e2e


import com.tusuploaderservice.dtos.PaginatedResponse
import com.tusuploaderservice.dtos.UploadDTO
import com.tusuploaderservice.models.File
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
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
import com.tusuploaderservice.config.TestJwtConfig
import org.springframework.web.util.UriComponentsBuilder
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Instant
import java.util.UUID
import kotlin.collections.get
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtConfig::class)
@Testcontainers
class FileE2eTest(
    @Autowired private val test: TestRestTemplate,
    @Autowired private val fileRepository: FileRepository,
    @Autowired private val fileVersionRepository: FileVersionRepository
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
        test.restTemplate.interceptors.add { request, body, execution ->
            request.headers.setBearerAuth("test-token")
            execution.execute(request, body)
        }

        val fileList = fileRepository.saveAll(
            listOf(
                File(
                    latestFilename = "test1.txt",
                    latestSize = 100,
                    latestContentType = "application/octet-stream",
                    createdAt = Instant.now().minusSeconds(3600)
                ),
                File(
                    latestFilename = "image.png",
                    latestSize = 5000,
                    latestContentType = "application/octet-stream",
                    createdAt = Instant.now()
                )
            )
        )


    }

   //GET /api/files: 200
    @Test
    fun getFilteredFiles(){
        val uri = UriComponentsBuilder
            .fromUriString("/api/files")
            .queryParam("page", 0)
            .queryParam("pageSize", 10)
            .queryParam("sort", "createdAt-desc")
            .build()
            .toUri()

        // Act
        val response = test.exchange(
            uri,
            HttpMethod.GET,
            null,
            PaginatedResponse::class.java
        )

        // Assert
        assertEquals(HttpStatus.OK, response.statusCode)
        val body = response.body!!
        assertTrue(body.items.isNotEmpty())
        assertEquals(2, body.items.size)
        //assertEquals("test1.txt", body.items[0].latestFileName)
    }

    //GET /api/files/{id} : 200
    @Test
    fun getFile(){
        val file = fileRepository.findAll().toList()[0]

        val response = test.exchange("/api/files/${file.id}", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    //GET /api/files/{id} : 404
    @Test
    fun getFileNotFound(){
        val file = fileRepository.findAll().toList()[0]

        val response = test.exchange("/api/files/${UUID.randomUUID()}", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //PATCH /api/files/{id} : 204
    @Test
    fun patchFile(){
        val file = fileRepository.findAll().toList()[0]

        val headers = HttpHeaders()
        val body = mapOf("filename" to "test.txt")

        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/files/${file.id}", HttpMethod.PATCH, request, Void::class.java)

        assertEquals(HttpStatus.OK, response.statusCode)
    }

    //PATCH /api/files/{id} : 400
    @Test
    fun patchInvalidFileName(){
        val file = fileRepository.findAll().toList()[0]

        val headers = HttpHeaders()
        val body = mapOf("filename" to "")

        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/files/${file.id}", HttpMethod.PATCH, request, Void::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    //PATCH /api/files/{id} : 404
    @Test
    fun patchFileNotFound(){

        val headers = HttpHeaders()
        val body = mapOf("filename" to "test.txt")

        val request = HttpEntity(body, headers)

        val response = test.exchange("/api/files/${UUID.randomUUID()}", HttpMethod.PATCH, request, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //GET /api/files/{id}/download: 404
    @Test
    fun getFileDownloadNotFound(){
        val file = fileRepository.findAll().toList()[0]

        val response = test.exchange("/api/files/${file.id}/download", HttpMethod.GET, null, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
    }

    //POST /api/files/{id}/versions: 201
    @Test
    fun postCreateNewVersion(){
        val file = fileRepository.findAll().toList()[0]
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/${file.id}/versions", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))
    }
}