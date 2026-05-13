package com.tusuploaderservice.integration

import com.tusuploaderservice.config.TestJwtConfig
import com.tusuploaderservice.models.Upload
import com.tusuploaderservice.models.UploadStatus
import com.tusuploaderservice.repositories.UploadRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestJwtConfig::class)
class UploadControllerIntegrationTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val uploadRepository: UploadRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var initialUploadId: UUID

    @BeforeEach
    fun setup() {
        uploadRepository.deleteAll()
        entityManager.flush()
        entityManager.clear()

        val initialUpload = uploadRepository.save(
            Upload(
                size = 100L,
                totalOffset = 0L,
                status = UploadStatus.PENDING,
                metaFileName = "exists.txt",
                tempObjectKey = "temp/exists-key",
                ownerId = TestJwtConfig.TEST_USER_ID,
                department = "Engineering"
            )
        )

        entityManager.flush()
        entityManager.clear()

        initialUploadId = initialUpload.id!!
    }

    private fun authAdmin() =
        jwt().jwt {
            it.claim("sub", TestJwtConfig.TEST_USER_ID)
                .claim("realm_access", mapOf("roles" to listOf("admin")))
        }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))


    @Test
    fun `createUpload should return 401 without auth`() {
        mockMvc.perform(
            post("/api/files/uploads/")
                .header("Tus-Resumable", "1.0.0")
                .header("Upload-Length", "10")
                .header("Upload-Metadata", "filename aGVsbG8udHh0")
        )
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `createUpload should return 412 when tus version is unsupported`() {
        mockMvc.perform(
            post("/api/files/uploads/")
                .with(authAdmin())
                .header("Tus-Resumable", "999.999.999")
                .header("Upload-Length", "10")
                .header("Upload-Metadata", "filename aGVsbG8udHh0")
        )
            .andExpect(status().isPreconditionFailed)
    }

    @Test
    fun `createUpload should return 400 when Upload-Length is missing`() {
        mockMvc.perform(
            post("/api/files/uploads/")
                .with(authAdmin())
                .header("Tus-Resumable", "1.0.0")
                .header("Upload-Metadata", "filename aGVsbG8udHh0")
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `createUpload should return 400 when filename metadata is missing`() {
        mockMvc.perform(
            post("/api/files/uploads/")
                .with(authAdmin())
                .header("Tus-Resumable", "1.0.0")
                .header("Upload-Length", "10")
                .header("Upload-Metadata", "size MTA=")
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `headUpload should return OK with offset headers for owner`() {
        mockMvc.perform(
            head("/api/files/uploads/{id}", initialUploadId)
                .with(authAdmin())
        )
            .andExpect(status().isOk)
            .andExpect(header().exists("tus-resumable"))
            .andExpect(header().string("upload-offset", "0"))
            .andExpect(header().string("upload-length", "100"))
    }

    @Test
    fun `headUpload should return 404 for unknown upload`() {
        mockMvc.perform(
            head("/api/files/uploads/{id}", UUID.randomUUID())
                .with(authAdmin())
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `patchUpload should return 400 for invalid content-type`() {
        mockMvc.perform(
            patch("/api/files/uploads/{id}", initialUploadId)
                .with(authAdmin())
                .contentType(MediaType.APPLICATION_JSON)
                .header("Tus-Resumable", "1.0.0")
                .header("upload-offset", "0")
                .header("Upload-Metadata", "filename eGZha2UudHh0")
                .content("{}")
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `patchUpload should return 409 for invalid upload offset`() {
        mockMvc.perform(
            patch("/api/files/uploads/{id}", initialUploadId)
                .with(authAdmin())
                .contentType("application/offset+octet-stream")
                .header("Tus-Resumable", "1.0.0")
                .header("upload-offset", "5")
                .content("abc")
        )
            .andExpect(status().isConflict)
    }

    @Test
    fun `deleteUpload should return 412 when termination extension is missing`() {
        mockMvc.perform(
            delete("/api/files/uploads/{id}", initialUploadId)
                .with(authAdmin())
                .header("Tus-Resumable", "1.0.0")
                .header("Tus-Extension", "foo,bar")
        )
            .andExpect(status().isPreconditionFailed)
    }
}
