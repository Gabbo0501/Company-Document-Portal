package com.tusuploaderservice.e2e

import com.tusuploaderservice.config.TestJwtConfig
import com.tusuploaderservice.dtos.UploadDTO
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
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(TestJwtConfig::class)
class UploadE2eTest(
    @Autowired private val test: TestRestTemplate
) {
    @BeforeEach
    fun setup() {
        test.restTemplate.interceptors.clear()
        test.restTemplate.interceptors.add { request, body, execution ->
            request.headers.setBearerAuth("test-token")
            execution.execute(request, body)
        }
    }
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

    //OPTIONS /api/files/uploads: 204
    @Test
    fun optionsServerCapabilities(){
        val headers = HttpHeaders()
        val entity = HttpEntity<Void>(headers)

        val response = test.exchange("/api/files/uploads", HttpMethod.OPTIONS, entity, UploadDTO::class.java)

        assertEquals(HttpStatus.NO_CONTENT, response.statusCode)

    }

    //POST /api/files/uploads: 201
    @Test
    fun postCreateNewUpload(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))
    }

    //POST /api/files/uploads: 400
    @Test
    fun postMissingUploadLength(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    //POST /api/files/uploads: 400
    @Test
    fun postInvalidMetadata(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "sadSVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
    }

    //POST /api/files/uploads: 412
    @Test
    fun postUnsupportedTusVersion(){
        val headers = HttpHeaders().apply {
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.PRECONDITION_FAILED, response.statusCode)
    }


    //POST /api/files/uploads: 413
    @Test
    fun postUploadTooLarge(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10737411825")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, response.statusCode)
    }

    //HEAD /api/files/uploads/{id}: 404
    @Test
    fun headUploadNotFound(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val headers1= HttpHeaders()
        val entity1 = HttpEntity<Void>(headers1)

        val response1=test.exchange("/api/files/uploads/${UUID.randomUUID()}", HttpMethod.HEAD, entity1, UploadDTO::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response1.statusCode)
    }

    //PATCH /api/files/uploads/{id}: 404
    @Test
    fun patchUploadNotFound(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))


        val chunk = "Test Chunk".toByteArray()
        val headers1= HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Offset", "0")
            set("Content-Type", "application/offset+octet-stream")
        }

        val request1 = HttpEntity(chunk, headers1)

        val response1 = test.exchange("/api/files/uploads/${UUID.randomUUID()}", HttpMethod.PATCH, request1, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response1.statusCode)
    }

    //PATCH /api/files/uploads/{id}: 409
    @Test
    fun patchInvalidOffset(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val chunk = "Test Chunk".toByteArray()
        val headers1= HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("upload-offset", "1")
            set("Content-Type", "application/offset+octet-stream")
        }

        val request1 = HttpEntity(chunk, headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.PATCH, request1, Void::class.java)

        assertEquals(HttpStatus.CONFLICT, response1.statusCode)
    }

    //PATCH /api/files/uploads/{id}: 409
    @Test
    fun patchMissingOffset(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val chunk = "Test Chunk".toByteArray()
        val headers1= HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Content-Type", "application/offset+octet-stream")
        }

        val request1 = HttpEntity(chunk, headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.PATCH, request1, Void::class.java)

        assertEquals(HttpStatus.CONFLICT, response1.statusCode)
    }

    //PATCH /api/files/uploads/{id}: 412
    @Test
    fun patchUnsupportedTusVersion(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "10000")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val chunk = "Test Chunk".toByteArray()
        val headers1= HttpHeaders().apply {
            set("Upload-Offset", "0")
            set("Content-Type", "application/offset+octet-stream")
        }

        val request1 = HttpEntity(chunk, headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.PATCH, request1, Void::class.java)

        assertEquals(HttpStatus.PRECONDITION_FAILED, response1.statusCode)
    }

    //PATCH /api/files/uploads/{id}: 413
    @Test
    fun patchChunkTooLarge(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "1")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val chunk = "Test Chunk".toByteArray()
        val headers1= HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Offset", "0")
            set("Content-Type", "application/offset+octet-stream")
        }

        val request1 = HttpEntity(chunk, headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.PATCH, request1, Void::class.java)

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, response1.statusCode)
    }

    //DELETE /api/files/uploads/{id}: 204
    @Test
    fun deleteUpload(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "0")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val headers1 = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Tus-Extension", "creation, termination")
        }

        val request1 = HttpEntity<UploadDTO>(headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.DELETE, request1, Void::class.java)

        assertEquals(HttpStatus.NO_CONTENT, response1.statusCode)
    }

    //DELETE /api/files/uploads/{id}: 404
    @Test
    fun deleteUploadNotFound(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "0")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val headers1 = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Tus-Extension", "creation, termination")
        }

        val request1 = HttpEntity<UploadDTO>(headers1)

        val response1 = test.exchange("/api/files/uploads/${UUID.randomUUID()}", HttpMethod.DELETE, request1, Void::class.java)

        assertEquals(HttpStatus.NOT_FOUND, response1.statusCode)
    }

    //DELETE /api/files/uploads/{id}: 412
    @Test
    fun deleteUnsupportedTusVersion(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "0")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val headers1 = HttpHeaders().apply {
            set("Tus-Extension", "creation, termination")
        }

        val request1 = HttpEntity<UploadDTO>(headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.DELETE, request1, Void::class.java)

        assertEquals(HttpStatus.PRECONDITION_FAILED, response1.statusCode)
    }

    //DELETE /api/files/uploads/{id}: 412
    @Test
    fun deleteUnsupportedTusExtension(){
        val headers = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Upload-Metadata", "filename SVBUTF9SZXBvcnRfMiAoMikuemlw")
            set("Upload-Length", "0")
        }
        val request = HttpEntity<UploadDTO>(headers)

        val response=test.postForEntity("/api/files/uploads", request, Map::class.java)

        assertEquals(HttpStatus.CREATED, response.statusCode)
        assertNotNull(response.body?.get("id"))

        val id = response.body?.get("id").toString()

        val headers1 = HttpHeaders().apply {
            set("Tus-Resumable", "1.0.0")
            set("Tus-Extension", "creation")
        }

        val request1 = HttpEntity<UploadDTO>(headers1)

        val response1 = test.exchange("/api/files/uploads/${id}", HttpMethod.DELETE, request1, Void::class.java)

        assertEquals(HttpStatus.PRECONDITION_FAILED, response1.statusCode)
    }
}
