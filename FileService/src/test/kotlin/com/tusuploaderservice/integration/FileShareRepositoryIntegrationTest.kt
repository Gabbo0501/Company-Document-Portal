package com.tusuploaderservice.integration

import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.hibernate.exception.ConstraintViolationException
import jakarta.persistence.EntityManager

class FileShareRepositoryIntegrationTest @Autowired constructor(
    private val fileShareRepository: FileShareRepository,
    private val fileRepository: FileRepository,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var testFile1: File
    private lateinit var testFile2: File
    private lateinit var shareA: FileShare
    private val userIdA = "user-A"
    private val userIdB = "user-B"

    @BeforeEach
    fun setup() {
        fileShareRepository.deleteAll()
        fileRepository.deleteAll()

        entityManager.flush()
        entityManager.clear()

        testFile1 = fileRepository.save(File(ownerId = "owner-1"))
        testFile2 = fileRepository.save(File(ownerId = "owner-2"))

        shareA =
            fileShareRepository.save(FileShare(file = testFile1, sharedWith = userIdA, permission = Permission.READ))
        fileShareRepository.save(FileShare(file = testFile1, sharedWith = userIdB, permission = Permission.WRITE))
        fileShareRepository.save(FileShare(file = testFile2, sharedWith = userIdA, permission = Permission.READ))

        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `should find all shares for a specific file ID`() {
        val shares = fileShareRepository.findByFileId(testFile1.id!!)

        assertEquals(2, shares.size)
        assertTrue(shares.any { it.sharedWith == userIdA && it.permission == Permission.READ })
        assertTrue(shares.any { it.sharedWith == userIdB && it.permission == Permission.WRITE })
    }

    @Test
    fun `should find all files shared with a specific user`() {
        val shares = fileShareRepository.findBySharedWith(userIdA)

        assertEquals(2, shares.size)
        assertTrue(shares.any { it.file?.id == testFile1.id })
        assertTrue(shares.any { it.file?.id == testFile2.id })
    }

    @Test
    fun `should find a specific share by file ID and user ID`() {
        val share = fileShareRepository.findByFileIdAndSharedWith(testFile1.id!!, userIdB)

        assertNotNull(share)
        assertEquals(Permission.WRITE, share!!.permission)
    }

    @Test
    fun `should throw exception when saving duplicate file and user share`() {
        val duplicateShare = FileShare(file = testFile1, sharedWith = userIdA, permission = Permission.WRITE)

        assertThrows<ConstraintViolationException> {
            fileShareRepository.save(duplicateShare)
            entityManager.flush()
        }
    }

    @Test
    fun `should delete a specific share by file ID and share ID`() {
        val shareId = shareA.id!!
        val fileId = testFile1.id!!

        val deletedCount = fileShareRepository.deleteByFileIdAndId(fileId, shareId)

        assertEquals(1, deletedCount)

        assertFalse(fileShareRepository.findById(shareId).isPresent)
    }
}