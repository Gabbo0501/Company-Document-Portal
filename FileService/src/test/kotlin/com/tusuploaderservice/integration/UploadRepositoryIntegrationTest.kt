package com.tusuploaderservice.integration

import com.tusuploaderservice.config.MinIOProperties
import com.tusuploaderservice.models.*
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.UploadRepository
import com.tusuploaderservice.services.UploadService
import io.minio.MinioClient
import io.minio.RemoveObjectArgs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.security.test.context.support.WithMockUser
import com.tusuploaderservice.config.TestJwtConfig
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

@SpringBootTest
@Import(TestJwtConfig::class)
@WithMockUser(username = TestJwtConfig.TEST_USER_ID, roles = ["admin", "manager", "staff"])
class UploadRepositoryFlowIntegrationTest @Autowired constructor(
    private val uploadService: UploadService,
    private val uploadRepository: UploadRepository,
    private val fileRepository: FileRepository,
    private val minioClient: MinioClient,
    private val minioProperties: MinIOProperties,
    private val entityManager: EntityManager
) : IntegrationTest() {

    private lateinit var pendingUpload: Upload
    private val testBucket by lazy { minioProperties.bucket }
    private val tempObjectKey = "tus/temp/test-upload-key-${UUID.randomUUID()}"
    private val fileContent = "0123456789"
    private val totalSize = fileContent.length.toLong()

    @BeforeEach
    fun setUp() {
        uploadRepository.deleteAll()
        fileRepository.deleteAll()

        minioClient.putObject(
            io.minio.PutObjectArgs.builder()
                .bucket(testBucket)
                .`object`(tempObjectKey)
                .stream(ByteArrayInputStream(fileContent.toByteArray()), totalSize, -1)
                .contentType("text/plain")
                .build()
        )

        pendingUpload = uploadRepository.save(
            Upload(
                size = totalSize,
                totalOffset = 0L,
                status = UploadStatus.UPLOADING,
                mergeMode = MergeMode.SERVER_SIDE,
                metaFileName = "document.txt",
                metaContentType = "text/plain",
                metaChecksum = "placeholder-checksum",
                tempObjectKey = tempObjectKey,
                ownerId = TestJwtConfig.TEST_USER_ID,
                department = "Engineering"
            )
        )
    }

    // These tests require proper MinIO and security context setup
    
    @Test
    fun `should complete upload flow by moving file and updating database`() {
        val uploadId = pendingUpload.id!!
        val finalChunk = fileContent.toByteArray(StandardCharsets.UTF_8)

        val newOffset = uploadService.appendChunk(uploadId.toString(), 0L, finalChunk, null)

        entityManager.flush()
        entityManager.clear()

        val uploadAfterCompletion = uploadRepository.findById(uploadId)
        assertTrue(
            uploadAfterCompletion.isEmpty,
            "L'entità Upload dovrebbe essere stata eliminata dal service dopo il completamento."
        )

        val newFile = fileRepository.findAll().maxByOrNull { it.createdAt }

        assertNotNull(newFile, "Il nuovo File entity deve essere stato creato nel DB.")

        assertEquals(pendingUpload.metaFileName, newFile!!.latestFilename)
        assertEquals(pendingUpload.size, newFile.latestSize)
        assertTrue(newFile.versions.isNotEmpty(), "Il File deve avere almeno una FileVersion associata.")

        val finalObjectKey = newFile.versions.first().objectKey

        val finalFileStream = minioClient.getObject(
            io.minio.GetObjectArgs.builder()
                .bucket(testBucket)
                .`object`(finalObjectKey)
                .build()
        )

        val retrievedContent = finalFileStream.readAllBytes().toString(StandardCharsets.UTF_8)
        assertEquals(fileContent, retrievedContent, "Il contenuto del file finale salvato in MinIO deve corrispondere.")

        // Cleanup
        try {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(testBucket).`object`(finalObjectKey).build())
        } catch (_: Exception) {}
    }

    @Test
    fun `should update offset but not complete when appendChunk is partial`() {
        val partialChunk = "01234".toByteArray(StandardCharsets.UTF_8)
        val expectedOffset = 5L

        val newOffset = uploadService.appendChunk(pendingUpload.id.toString(), 0L, partialChunk, null)

        entityManager.flush()
        entityManager.clear()

        val updatedUpload = uploadRepository.findById(pendingUpload.id!!).orElseThrow()

        assertEquals(expectedOffset, newOffset, "L'offset restituito deve essere 5.")
        assertEquals(UploadStatus.UPLOADING, updatedUpload.status, "Lo stato deve rimanere UPLOADING.")
        assertEquals(expectedOffset, updatedUpload.totalOffset, "L'offset nel DB deve essere aggiornato.")
    }

    @Test
    fun `should resume upload successfully when sending chunk with correct offset`() {
        val firstChunk = "0123".toByteArray(StandardCharsets.UTF_8)
        val initialOffset = 0L
        uploadService.appendChunk(pendingUpload.id.toString(), initialOffset, firstChunk, null)

        entityManager.flush()
        entityManager.clear()

        val secondChunk = "456789".toByteArray(StandardCharsets.UTF_8)
        val expectedOffset = 10L

        val newOffset = uploadService.appendChunk(pendingUpload.id.toString(), 4L, secondChunk, null)

        entityManager.flush()
        entityManager.clear()

        // After completing to totalSize=10, the upload should be finalized
        val uploadAfterCompletion = uploadRepository.findById(pendingUpload.id!!)
        assertTrue(uploadAfterCompletion.isEmpty, "Upload should be removed after completion")
    }

    @Test
    fun `should prevent chunk append and maintain DB state when client sends incorrect offset`() {
        val firstChunk = "0123".toByteArray(StandardCharsets.UTF_8)
        uploadService.appendChunk(pendingUpload.id.toString(), 0L, firstChunk, null)

        entityManager.flush()
        entityManager.clear()

        val badOffset = 0L
        val chunk = "5".toByteArray(StandardCharsets.UTF_8)

        assertThrows<com.tusuploaderservice.exceptions.InvalidUploadOffset> {
            uploadService.appendChunk(pendingUpload.id.toString(), badOffset, chunk, null)
        }

        entityManager.clear()
        val uploadAfterError = uploadRepository.findById(pendingUpload.id!!).orElseThrow()

        assertEquals(4L, uploadAfterError.totalOffset, "L'offset del DB deve essere rimasto 4L dopo l'errore InvalidUploadOffset.")
        assertEquals(UploadStatus.UPLOADING, uploadAfterError.status, "Lo stato deve rimanere UPLOADING.")
    }
}