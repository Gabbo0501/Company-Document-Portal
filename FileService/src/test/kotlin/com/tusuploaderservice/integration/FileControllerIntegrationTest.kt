package com.tusuploaderservice.integration

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.dtos.MetadataUpdate
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.models.SensitivityLevel
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceUnitUtil
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.context.annotation.Import
import org.springframework.security.core.authority.SimpleGrantedAuthority
import com.tusuploaderservice.config.TestJwtConfig

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestJwtConfig::class)
class FileControllerIntegrationTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val fileRepository: FileRepository,
    private val fileVersionRepository: FileVersionRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private val objectMapper = ObjectMapper()
    private lateinit var existingFile: File
    private lateinit var smallFile: File
    private val ownerId = "test-user-123"

    @BeforeEach
    fun setUp() {
        fileRepository.deleteAll()
        entityManager.flush()
        entityManager.clear()

        existingFile = fileRepository.save(
            File(
                ownerId = ownerId,
                latestFilename = "large.pdf",
                latestSize = 500L,
                department = "Engineering"
            )
        )

        // Create a FileVersion and link it as currentVersion (required by /ai-metadata)
        val existingVersion = fileVersionRepository.save(
            FileVersion(
                file = existingFile,
                versionNumber = 1L,
                size = 500L,
                checksum = "checksum-large",
                contentType = "application/pdf",
                filename = "large.pdf",
                objectKey = "obj-large-${existingFile.id}",
                // AI fields can stay default/nullable; only existence of the version matters for these integration tests
                aiProcessingStatus = com.tusuploaderservice.models.AiProcessingStatus.COMPLETED,
                aiSensitivity = SensitivityLevel.PUBLIC
            )
        )

        existingFile.currentVersion = existingVersion
        fileRepository.save(existingFile)

        smallFile = fileRepository.save(
            File(
                ownerId = ownerId,
                latestFilename = "small.txt",
                latestSize = 10L,
                department = "Engineering"
            )
        )

        // Optional: also create a version for smallFile so other endpoints never hit "no current version"
        val smallVersion = fileVersionRepository.save(
            FileVersion(
                file = smallFile,
                versionNumber = 1L,
                size = 10L,
                checksum = "checksum-small",
                contentType = "text/plain",
                filename = "small.txt",
                objectKey = "obj-small-${smallFile.id}",
                aiProcessingStatus = com.tusuploaderservice.models.AiProcessingStatus.COMPLETED,
                aiSensitivity = SensitivityLevel.PUBLIC
            )
        )
        smallFile.currentVersion = smallVersion
        fileRepository.save(smallFile)

        entityManager.flush()
        entityManager.clear()
    }

    // ── GET /api/files/{id} ──────────────────────────────────────────────────

    @Test
    fun `should successfully retrieve file by ID`() {
        val fileId = existingFile.id!!

        mockMvc.perform(
            get("/api/files/{id}", fileId)
                .with(jwt().jwt { it.claim("sub", ownerId); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(fileId.toString()))
            .andExpect(jsonPath("$.latestFileName").value(existingFile.latestFilename))
    }

    @Test
    fun `should return 404 when getting non-existent file`() {
        val fakeId = java.util.UUID.randomUUID()

        mockMvc.perform(
            get("/api/files/{id}", fakeId)
                .with(jwt().jwt { it.claim("sub", ownerId); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `should return 401 when accessing file without authentication`() {
        mockMvc.perform(get("/api/files/{id}", existingFile.id))
            .andExpect(status().isUnauthorized)
    }

    // ── PATCH /api/files/{id} ───────────────────────────────────────────────

    @Test
    fun `should successfully update file metadata via PATCH and verify DB update`() {
        val newFilename = "new_report.docx"
        val fileId = existingFile.id!!

        mockMvc.perform(
            patch("/api/files/{id}", fileId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(MetadataUpdate(filename = newFilename)))
                .with(jwt().jwt { it.claim("sub", ownerId); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.latestFileName").value(newFilename))

        val fileInDb = fileRepository.findById(fileId).orElseThrow()
        kotlin.test.assertEquals(newFilename, fileInDb.latestFilename)
    }

    @Test
    fun `should return 400 when patching file with blank filename`() {
        mockMvc.perform(
            patch("/api/files/{id}", existingFile.id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(MetadataUpdate(filename = "   ")))
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `should return 401 when patching file without authentication`() {
        mockMvc.perform(
            patch("/api/files/{id}", existingFile.id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(MetadataUpdate(filename = "x.pdf")))
        )
            .andExpect(status().isUnauthorized)
    }

    // ── DELETE /api/files/{id} ───────────────────────────────────────────────

    @Test
    fun `should soft-delete a file and return 204`() {
        mockMvc.perform(
            delete("/api/files/{id}", existingFile.id)
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isNoContent)
    }

    @Test
    fun `should return 404 when deleting non-existent file`() {
        val fakeId = java.util.UUID.randomUUID()

        mockMvc.perform(
            delete("/api/files/{id}", fakeId)
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `should return 401 when deleting file without authentication`() {
        mockMvc.perform(delete("/api/files/{id}", existingFile.id))
            .andExpect(status().isUnauthorized)
    }

    // ── GET /api/files (filterFiles) ─────────────────────────────────────────

    @Test
    fun `should return 401 when accessing file list without authentication`() {
        mockMvc.perform(get("/api/files"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `should return 403 when user has guest role on file list`() {
        mockMvc.perform(
            get("/api/files")
                .with(jwt().jwt { it.claim("sub", "guest") }.authorities(SimpleGrantedAuthority("ROLE_GUEST")))
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `admin can access file list and sees all files`() {
        mockMvc.perform(
            get("/api/files")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `manager can access file list and sees own files`() {
        mockMvc.perform(
            get("/api/files")
                .with(jwt().jwt { it.claim("sub", ownerId); it.claim("realm_access", mapOf("roles" to listOf("manager"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_MANAGER")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `staff can access file list and sees own files`() {
        mockMvc.perform(
            get("/api/files")
                .with(jwt().jwt { it.claim("sub", ownerId); it.claim("realm_access", mapOf("roles" to listOf("staff"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `should filter files by filename query param`() {
        mockMvc.perform(
            get("/api/files").param("filename", "large")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].latestFileName").value("large.pdf"))
    }

    @Test
    fun `should respect page and pageSize query params`() {
        mockMvc.perform(
            get("/api/files").param("page", "0").param("pageSize", "1")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(1))
    }

    @Test
    fun `should sort files by filename ascending`() {
        mockMvc.perform(
            get("/api/files").param("sort", "filename-asc")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].latestFileName").value("large.pdf"))
    }

    @Test
    fun `should apply page coercion when page negative and pageSize out of bounds`() {
        mockMvc.perform(
            get("/api/files")
                .param("page", "-5")
                .param("pageSize", "0")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(1))
    }

    @Test
    fun `should parse valid status case-insensitively`() {
        mockMvc.perform(
            get("/api/files")
                .param("status", "completed")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            // existingFile + smallFile have COMPLETED versions
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `should set status to null when status is invalid`() {
        mockMvc.perform(
            get("/api/files")
                .param("status", "NOT_A_REAL_STATUS")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `should set invalid date params to null without failing`() {
        mockMvc.perform(
            get("/api/files")
                .param("createdAt", "definitely-not-a-date")
                .param("createdAfter", "also-bad")
                .param("completedBefore", "bad")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `should sort using field-direction with desc`() {
        mockMvc.perform(
            get("/api/files").param("sort", "filename-desc")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].latestFileName").value("small.txt"))
    }

    @Test
    fun `should default sort direction to ASC when direction is missing`() {
        mockMvc.perform(
            get("/api/files").param("sort", "filename")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].latestFileName").value("large.pdf"))
    }

    @Test
    fun `should ignore blank sort param`() {
        mockMvc.perform(
            get("/api/files").param("sort", "   ")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `should filter files by minSize and maxSize`() {
        mockMvc.perform(
            get("/api/files").param("minSize", "100").param("maxSize", "1000")
                .with(jwt().jwt { it.claim("sub", "admin-user"); it.claim("realm_access", mapOf("roles" to listOf("admin"))) }
                    .authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].latestFileName").value("large.pdf"))
    }

    // ── GET /api/files/my ────────────────────────────────────────────────────

    @Test
    fun `getMyFiles returns files owned by current user`() {
        mockMvc.perform(
            get("/api/files/my")
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `getMyFiles returns 401 without authentication`() {
        mockMvc.perform(get("/api/files/my"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `getMyFiles returns 403 for guest role`() {
        mockMvc.perform(
            get("/api/files/my")
                .with(jwt().jwt { it.claim("sub", "guest") }.authorities(SimpleGrantedAuthority("ROLE_GUEST")))
        )
            .andExpect(status().isForbidden)
    }

    // ── GET /api/files/all ───────────────────────────────────────────────────

    @Test
    fun `getAllFiles returns all files for admin`() {
        mockMvc.perform(
            get("/api/files/all")
                .with(jwt().jwt { it.claim("sub", "admin") }.authorities(SimpleGrantedAuthority("ROLE_ADMIN")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items.length()").value(2))
    }

    @Test
    fun `getAllFiles returns 403 for staff role`() {
        mockMvc.perform(
            get("/api/files/all")
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isForbidden)
    }

    // ── GET /api/files/department ────────────────────────────────────────────

    @Test
    fun `getDepartmentFiles returns 200 for staff role`() {
        mockMvc.perform(
            get("/api/files/department")
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `getDepartmentFiles returns 200 for manager`() {
        mockMvc.perform(
            get("/api/files/department")
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_MANAGER")))
        )
            .andExpect(status().isOk)
    }

    // ── GET /api/files/shared ────────────────────────────────────────────────

    @Test
    fun `getSharedFiles returns 200 for staff`() {
        mockMvc.perform(
            get("/api/files/shared")
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `getSharedFiles returns 401 without auth`() {
        mockMvc.perform(get("/api/files/shared"))
            .andExpect(status().isUnauthorized)
    }

    // ── GET /api/files/{fileId}/ai-metadata ──────────────────────────────────

    @Test
    fun `getAiMetadata returns 200 for authenticated user`() {
        mockMvc.perform(
            get("/api/files/{fileId}/ai-metadata", existingFile.id)
                .with(jwt().jwt { it.claim("sub", ownerId) }.authorities(SimpleGrantedAuthority("ROLE_STAFF")))
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `getAiMetadata returns 401 without auth`() {
        mockMvc.perform(get("/api/files/{fileId}/ai-metadata", existingFile.id))
            .andExpect(status().isUnauthorized)
    }

    // ── POST /api/files/{fileId}/ai-retry ────────────────────────────────────

    @Test
    fun `retryAiProcessing returns 401 without auth`() {
        mockMvc.perform(post("/api/files/{fileId}/ai-retry", existingFile.id))
            .andExpect(status().isUnauthorized)
    }
}
