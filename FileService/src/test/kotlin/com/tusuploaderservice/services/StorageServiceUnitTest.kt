package com.tusuploaderservice.services

import com.tusuploaderservice.config.MinIOProperties
import com.tusuploaderservice.exceptions.*
import com.tusuploaderservice.models.File
import io.minio.MinioClient
import io.minio.StatObjectArgs
import io.minio.RemoveObjectsArgs
import io.minio.ListObjectsArgs
import io.mockk.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class StorageServiceUnitTest {

    private lateinit var minioClient: MinioClient
    private lateinit var properties: MinIOProperties
    private lateinit var storageService: StorageService

    @BeforeEach
    fun setup() {
        minioClient = mockk()
        properties = MinIOProperties().apply {
            // These values are only used to build MinIO args; no real IO happens in tests.
            // bucket must be non-null.
            bucket = "test-bucket"
            url = "http://localhost:9000"
            accessKey = "access"
            secretKey = "secret"
        }

        storageService = StorageService(minioClient = minioClient, properties = properties)
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    private fun sampleFile(): File =
        File(
            id = UUID.randomUUID(),
            ownerId = "owner",
            department = "Engineering",
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 10L
        ).apply {
            // Some StorageService paths access file.id only, so minimal instance is fine.
        }

    @Test
    fun `putChunkObject throws StorageWriteException when minio putObject fails`() {
        val uploadId = UUID.randomUUID()
        val input: InputStream = ByteArrayInputStream("hello".toByteArray())

        every { minioClient.putObject(any()) } throws RuntimeException("minio down")

        assertThrows<StorageWriteException> {
            storageService.putChunkObject(
                uploadId = uploadId,
                index = 0,
                input = input,
                size = 5L,
                contentType = "text/plain"
            )
        }
    }

    @Test
    fun `putFinalObject throws StorageWriteException when minio putObject fails`() {
        val uploadId = UUID.randomUUID()
        val file = sampleFile()
        val input: InputStream = ByteArrayInputStream("hello".toByteArray())

        every { minioClient.putObject(any()) } throws RuntimeException("minio down")

        assertThrows<StorageWriteException> {
            storageService.putFinalObject(
                uploadId = uploadId,
                filename = "my doc!.txt",
                input = input,
                size = 5L,
                contentType = null,
                file = file,
                version = 1L
            )
        }

        // also hits sanitize branch
        val objName = storageService.finalObjectName(uploadId, "my doc!.txt", file, 1L)
        assertEquals(true, objName.contains("uploads/${file.id}/v1/"))
    }

    @Test
    fun `getObject throws StorageReadException when minio getObject fails`() {
        val objectKey = "uploads/some/key"

        every { minioClient.getObject(any()) } throws RuntimeException("read error")

        assertThrows<StorageReadException> {
            storageService.getObject(objectKey)
        }
    }

    @Test
    fun `deleteObject throws StorageException when minio removeObject fails`() {
        val objectKey = "uploads/some/key"

        every { minioClient.removeObject(any()) } throws RuntimeException("delete error")

        assertThrows<StorageException> {
            storageService.deleteObject(objectKey)
        }
    }

    @Test
    fun `statObjectSize returns size when statObject succeeds`() {
        val objectKey = "uploads/some/key"
        val stat = mockk<io.minio.StatObjectResponse>()
        every { stat.size() } returns 123L
        every { minioClient.statObject(any<StatObjectArgs>()) } returns stat

        val result = storageService.statObjectSize(objectKey)

        assertEquals(123L, result)
    }

    @Test
    fun `statObjectSize throws StorageNotFoundException when statObject fails`() {
        val objectKey = "uploads/missing/key"

        every { minioClient.statObject(any<StatObjectArgs>()) } throws RuntimeException("not found")

        assertThrows<StorageNotFoundException> {
            storageService.statObjectSize(objectKey)
        }
    }

}
