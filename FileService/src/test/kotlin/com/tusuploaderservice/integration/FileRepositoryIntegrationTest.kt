package com.tusuploaderservice.integration

import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import jakarta.persistence.EntityManager

class FileRepositoryIntegrationTest @Autowired constructor(
    private val fileRepository: FileRepository,
    private val fileVersionRepository: FileVersionRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var testFile: File
    private lateinit var testVersion: FileVersion
    private lateinit var secondaryVersion: FileVersion

    @BeforeEach
    fun setup() {
        fileRepository.deleteAll()
        fileVersionRepository.deleteAll()

        testFile = fileRepository.save(File(ownerId = "owner-1", latestFilename = "initial.doc"))

        testVersion = fileVersionRepository.save(
            FileVersion(
                file = testFile,
                versionNumber = 1,
                size = 500L,
                filename = "initial.doc",
                objectKey = "minio/test-key-1"
            )
        )

        secondaryVersion = fileVersionRepository.save(
            FileVersion(
                file = testFile,
                versionNumber = 2,
                size = 1000L,
                filename = "second.doc",
                objectKey = "minio/test-key-2"
            )
        )

        testFile.versions.add(testVersion)
        testFile.versions.add(secondaryVersion)
        testFile.currentVersion = testVersion

        testFile = fileRepository.save(testFile)

        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `should save and retrieve file with correct metadata`() {
        val foundFile = fileRepository.findById(testFile.id!!).orElse(null)

        assertNotNull(foundFile)
        assertEquals("owner-1", foundFile!!.ownerId)
        assertEquals("initial.doc", foundFile.latestFilename)
        assertEquals(500L, foundFile.versions.firstOrNull { it.versionNumber == 1L }?.size)
    }

    @Test
    fun `should maintain OneToOne relationship with currentVersion`() {
        val foundFile = fileRepository.findById(testFile.id!!).orElseThrow()

        assertNotNull(foundFile.currentVersion)
        assertEquals(testVersion.id, foundFile.currentVersion!!.id)
    }

    @Test
    fun `should retrieve all versions from OneToMany relationship`() {
        val foundFile = fileRepository.findById(testFile.id!!).orElseThrow()

        assertEquals(2, foundFile.versions.size)
        assertTrue(foundFile.versions.any { it.versionNumber == 1L })
        assertTrue(foundFile.versions.any { it.versionNumber == 2L })
    }

    @Test
    fun `should update latest metadata cache`() {
        val updatedFilename = "updated_name.docx"
        val updatedChecksum = "new_checksum"

        testFile.latestFilename = updatedFilename
        testFile.latestChecksum = updatedChecksum

        val updatedFile = fileRepository.save(testFile)

        assertEquals(updatedFilename, updatedFile.latestFilename)
        assertEquals(updatedChecksum, updatedFile.latestChecksum)
    }

    @Test
    fun `should soft delete file versions when file is deleted (Cascade)`() {
        val fileId = testFile.id!!

        fileRepository.deleteById(fileId)

        assertFalse(fileRepository.findById(fileId).isPresent)

        val versionsExist = fileVersionRepository.findAll().any { it.file.id == fileId }
        assertFalse(versionsExist, "Le FileVersion associate dovevano essere eliminate tramite CascadeType.ALL.")
    }
}