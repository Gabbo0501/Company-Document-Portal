package com.tusuploaderservice.integration

import com.tusuploaderservice.config.TestJwtConfig
import com.tusuploaderservice.exceptions.FileNotFoundException
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.services.FileShareService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.security.test.context.support.WithMockUser
import jakarta.persistence.EntityManager
import java.util.UUID

@Import(TestJwtConfig::class)
@WithMockUser(username = TestJwtConfig.TEST_USER_ID, roles = ["admin", "manager", "staff"])
class FileShareServiceIntegrationTest @Autowired constructor(
    private val fileShareService: FileShareService,
    private val fileRepository: FileRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var testFile: File
    private val ownerId = TestJwtConfig.TEST_USER_ID
    private val userIdA = UUID.randomUUID().toString()

    @BeforeEach
    fun setUp() {
        fileRepository.deleteAll()
        entityManager.flush()
        entityManager.clear()

        testFile = fileRepository.save(File(ownerId = ownerId, department = "Engineering"))
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `should throw FileNotFoundException when creating share for non-existent file`() {
        val nonExistentId = UUID.randomUUID()

        assertThrows<FileNotFoundException> {
            fileShareService.createShare(nonExistentId, userIdA, Permission.READ)
        }
    }
}

