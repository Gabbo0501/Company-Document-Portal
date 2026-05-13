package com.tusuploaderservice.integration

import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import jakarta.persistence.EntityManager

class FileVersionRepositoryIntegrationTest @Autowired constructor(
    private val fileVersionRepository: FileVersionRepository,
    private val fileRepository: FileRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var testFile: File

    @BeforeEach
    fun setup() {
        fileRepository.deleteAll()
        fileVersionRepository.deleteAll()

        testFile = fileRepository.save(File(ownerId = "owner-1"))
    }

    @Test
    fun `should save and retrieve multiple versions`() {
        val v1 = FileVersion(file = testFile, versionNumber = 1, objectKey = "k1", size = 10L, checksum = "c1")
        val v2 = FileVersion(file = testFile, versionNumber = 2, objectKey = "k2", size = 20L, checksum = "c2")

        fileVersionRepository.saveAll(listOf(v1, v2))

        val retrievedVersions = fileVersionRepository.findAll()
        assertEquals(2, retrievedVersions.size)
    }

    @Test
    fun `should throw exception when saving duplicate objectKey`() {
        val duplicateKey = "shared-minio-key"

        val v1 = FileVersion(file = testFile, versionNumber = 1, objectKey = duplicateKey, size = 10L, checksum = "c1")
        fileVersionRepository.save(v1)

        val v2 = FileVersion(file = testFile, versionNumber = 2, objectKey = duplicateKey, size = 20L, checksum = "c2")

        assertThrows<org.hibernate.exception.ConstraintViolationException> {
            fileVersionRepository.save(v2)
            entityManager.flush()
        }
    }

    @Test
    fun `should throw exception when saving duplicate versionNumber for same file`() {
        val versionNum = 5L

        val v1 = FileVersion(file = testFile, versionNumber = versionNum, objectKey = "k_v1", size = 10L, checksum = "c1")
        fileVersionRepository.save(v1)

        val v2 = FileVersion(file = testFile, versionNumber = versionNum, objectKey = "k_v2", size = 20L, checksum = "c2")

        assertThrows<org.hibernate.exception.ConstraintViolationException> {
            fileVersionRepository.save(v2)
            entityManager.flush()
        }
    }
}