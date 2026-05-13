package com.tusuploaderservice.integration

import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.util.UUID
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.context.annotation.Import
import org.springframework.security.test.context.support.WithMockUser
import com.tusuploaderservice.config.TestJwtConfig

private fun jwtUser(userId: String, roles: List<String> = emptyList()): RequestPostProcessor =
    RequestPostProcessor { request ->
        val claims = mutableMapOf<String, Any>("sub" to userId)
        claims["realm_access"] = mapOf("roles" to roles)

        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claims { it.putAll(claims) }
            .build()

        val authorities = roles.map { SimpleGrantedAuthority("ROLE_" + it) }
        val authentication = JwtAuthenticationToken(jwt, authorities)
        SecurityContextHolder.getContext().authentication = authentication
        request
    }

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestJwtConfig::class)
class FileShareControllerIntegrationTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val fileRepository: FileRepository,
    private val fileShareRepository: FileShareRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var existingFile: File
    private lateinit var existingShare: FileShare
    private lateinit var fileForUserB: File
    private val ownerId = "owner-X"
    private val userIdA = UUID.randomUUID().toString()
    private val userIdB = UUID.randomUUID().toString()

    @BeforeEach
    fun setUp() {
        fileRepository.deleteAll()
        fileShareRepository.deleteAll()
        entityManager.flush()
        entityManager.clear()

        existingFile = fileRepository.save(File(ownerId = ownerId, department = "Engineering"))
        fileForUserB = fileRepository.save(File(ownerId = ownerId, department = "Engineering"))

        existingShare = fileShareRepository.save(
            FileShare(file = existingFile, sharedWith = userIdA, permission = Permission.READ)
        )
        fileShareRepository.save(
            FileShare(file = fileForUserB, sharedWith = userIdA, permission = Permission.READ)
        )

        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `should retrieve all shares for file ID`() {
        fileShareRepository.save(
            FileShare(file = existingFile, sharedWith = userIdB, permission = Permission.WRITE)
        )

        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId)
                        claims.claim("realm_access", mapOf("roles" to listOf("admin")))
                    }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(2))
    }

    @Test
    fun `should delete file share and return 204 No Content`() {
        mockMvc.perform(
            delete("/api/files/{id}/shares/{shareId}", existingFile.id, existingShare.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId)
                        claims.claim("realm_access", mapOf("roles" to listOf("admin")))
                    }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        )
            .andExpect(status().isNoContent)

        kotlin.test.assertEquals(0, fileShareRepository.findByFileId(existingFile.id!!).size)
    }

    @Test
    fun `should return 401 when accessing shares without authentication`() {
        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
        )
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `should return 403 when user lacks required role for shares`() {
        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", "guest-user")
                        claims.claim("realm_access", mapOf("roles" to listOf("guest")))
                    }.authorities(SimpleGrantedAuthority("ROLE_guest"))
                )
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `admin can access shares as owner`() {
        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId) // owner can always access
                        claims.claim("realm_access", mapOf("roles" to listOf("admin")))
                    }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `manager can access shares as owner`() {
        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId) // owner can always access
                        claims.claim("realm_access", mapOf("roles" to listOf("manager")))
                    }.authorities(SimpleGrantedAuthority("ROLE_MANAGER"))
                )
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `staff can access shares as owner`() {
        mockMvc.perform(
            get("/api/files/{id}/shares", existingFile.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId) // owner can always access
                        claims.claim("realm_access", mapOf("roles" to listOf("staff")))
                    }.authorities(SimpleGrantedAuthority("ROLE_STAFF"))
                )
        )
            .andExpect(status().isOk)
    }

    @Test
    fun `should return 404 when retrieving shares for non existing file`() {
        val nonExistingFileId = UUID.randomUUID()
        mockMvc.perform(
            get("/api/files/{id}/shares", nonExistingFileId)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId)
                        claims.claim("realm_access", mapOf("roles" to listOf("admin")))
                    }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `should return 404 when deleting a non existing share`() {
        val nonExistingShareId = UUID.randomUUID()
        mockMvc.perform(
            delete("/api/files/{id}/shares/{shareId}", existingFile.id, nonExistingShareId)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", ownerId)
                        claims.claim("realm_access", mapOf("roles" to listOf("admin")))
                    }.authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `staff can delete share as recipient even if not file owner`() {
        mockMvc.perform(
            delete("/api/files/{id}/shares/{shareId}", existingFile.id, existingShare.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", userIdA) // share recipient
                        claims.claim("realm_access", mapOf("roles" to listOf("staff")))
                    }.authorities(SimpleGrantedAuthority("ROLE_STAFF"))
                )
        )
            .andExpect(status().isNoContent)

        kotlin.test.assertEquals(0, fileShareRepository.findByFileId(existingFile.id!!).size)
    }

    @Test
    fun `should return 403 when deleting share for unauthorised user`() {
        val unauthorisedUserId = UUID.randomUUID().toString()
        mockMvc.perform(
            delete("/api/files/{id}/shares/{shareId}", existingFile.id, existingShare.id)
                .with(
                    jwt().jwt { claims ->
                        claims.claim("sub", unauthorisedUserId)
                        claims.claim("realm_access", mapOf("roles" to listOf("staff")))
                    }.authorities(SimpleGrantedAuthority("ROLE_STAFF"))
                )
        )
            .andExpect(status().isForbidden)
    }
}
